### Deployment on GCP

This document explains, step by step, how to reproduce the server deployment on
Google Cloud Platform (GCP).

Cloud Run runs the Spring Boot API and provides the base URL, and the PostgreSQL
database runs in a VM instance. Cloud Build deploys the API after each merge to
`main`.

Google Cloud commands should be run in **Cloud Shell** and can be accessed by
clicking the terminal icon in the top right of the project's Google Cloud
console. Run the PostgreSQL commands in the **VM's SSH** when the doc tells you
to switch terminals.

#### 1. Create the project and enable the APIs

In Google Cloud Console, open the project selector and click **New Project**.
Enter a project name and a unique project ID, select an organization if
applicable, and click **Create**. Select the new project and link a billing
account under **Billing**.

Next, open **Cloud Shell**. Replace `YOUR_PROJECT_ID` with your project's ID in
the below commands. Keep the Cloud Shell tab open throughout the setup so the
variables remain available.

```bash
PROJECT_ID='YOUR_PROJECT_ID'
REGION='us-east4'
ZONE='us-east4-c'
NETWORK='naisa-vpc'
DB_SUBNET='naisa-db'
VM='naisa-server'
VM_IP='10.150.0.10'
RUN_CIDR='10.90.0.0/26'
SERVICE='naisa-api'
DEPLOYER="user:$(gcloud config get-value account)"
RUNTIME_SA="naisa-run-runtime@$PROJECT_ID.iam.gserviceaccount.com"

gcloud projects describe "$PROJECT_ID" --format='value(projectId)'
```

Confirm that the last command prints your new project ID before you enable
services or create resources.

```bash
gcloud services enable compute.googleapis.com iam.googleapis.com \
  iap.googleapis.com oslogin.googleapis.com logging.googleapis.com \
  run.googleapis.com cloudbuild.googleapis.com \
  artifactregistry.googleapis.com secretmanager.googleapis.com \
  --project="$PROJECT_ID"
```

Clone `main` into Cloud Shell to get the scripts for the network and PostgreSQL
setup in steps 2 and 3. In step 5, configure Cloud Build to build the API from
`main` on GitHub.

```bash
git clone --branch main https://github.com/TypingHare/naisa.git "$HOME/naisa"
cd "$HOME/naisa"
```

#### 2. Create the private network and PostgreSQL VM

Create a custom VPC, a subnet for the database VM, and a reserved internal IP.
The example ranges for the VM and Cloud Run are separate. Cloud NAT gives the VM
outbound access to download packages. IAP provides SSH to the private VM.

```bash
gcloud compute networks create "$NETWORK" \
  --subnet-mode=custom --project="$PROJECT_ID"

gcloud compute networks subnets create "$DB_SUBNET" \
  --network="$NETWORK" --region="$REGION" --range=10.150.0.0/24 \
  --project="$PROJECT_ID"

gcloud compute addresses create naisa-db-ip \
  --region="$REGION" --subnet="$DB_SUBNET" --addresses="$VM_IP" \
  --project="$PROJECT_ID"

gcloud compute routers create naisa-router \
  --network="$NETWORK" --region="$REGION" --project="$PROJECT_ID"

gcloud compute routers nats create naisa-nat \
  --router=naisa-router --region="$REGION" \
  --nat-custom-subnet-ip-ranges="$DB_SUBNET" \
  --auto-allocate-nat-external-ips --project="$PROJECT_ID"

gcloud compute firewall-rules create naisa-ssh-from-iap \
  --network="$NETWORK" --direction=INGRESS --allow=tcp:22 \
  --source-ranges=35.235.240.0/20 --target-tags=naisa-iap-ssh \
  --project="$PROJECT_ID"

gcloud compute instances create "$VM" \
  --zone="$ZONE" --machine-type=e2-medium \
  --image-project=ubuntu-os-cloud --image-family=ubuntu-2404-lts-amd64 \
  --boot-disk-type=pd-balanced --boot-disk-size=20GB \
  --subnet="$DB_SUBNET" --private-network-ip="$VM_IP" --no-address \
  --no-service-account --no-scopes --metadata=enable-oslogin=TRUE \
  --tags=naisa-iap-ssh --project="$PROJECT_ID"
```

While still in the **Cloud Shell**, run the [network setup
script](../../deploy/cloud-run-network.sh) from the repository root. The script
creates the `naisa-run-egress` subnet in `$REGION`, applies the PostgreSQL
firewall rules to the VM, and prints the JDBC URL. After running the script, the
subnet can be found in the Console under **VPC network → VPC networks →
naisa-vpc → Subnets**.

```bash
bash deploy/cloud-run-network.sh "$PROJECT_ID" "$VM" "$ZONE" "$RUN_CIDR"
```

#### 3. Install and configure PostgreSQL

From **Cloud Shell**, copy the PostgreSQL setup script to the VM and open SSH.
If `gcloud` asks to create an SSH key, follow the prompt.

Project Owners already have IAP tunnel access and OS Admin Login. If you are
using a different role, ask a project IAM administrator for both permissions.

```bash
gcloud compute scp deploy/postgres-vm.sh "$VM:naisa-postgres-vm.sh" \
  --zone="$ZONE" --tunnel-through-iap --project="$PROJECT_ID"

gcloud compute ssh "$VM" \
  --zone="$ZONE" --tunnel-through-iap --project="$PROJECT_ID"
```

In the **VM's SSH session**, install PostgreSQL 18, then run the [database setup
script](../../deploy/postgres-vm.sh).

```bash
sudo apt-get update
sudo apt-get install -y postgresql-common
sudo /usr/share/postgresql-common/pgdg/apt.postgresql.org.sh
sudo apt-get update
sudo apt-get install -y postgresql-18 python3
sudo bash "$HOME/naisa-postgres-vm.sh" 10.150.0.10 10.90.0.0/26
```

Use the password prompt from `postgres-vm.sh` to set the PostgreSQL password
for `naisa`. When the script reports `accepting connections`, type `exit` to
return to Cloud Shell.

#### 4. Set up the runtime account, secret, and build permissions

In **Cloud Shell**, create the Cloud Run runtime account. Enter the PostgreSQL
password you set in step 3. The command below sends it directly to Secret
Manager.

```bash
gcloud iam service-accounts create naisa-run-runtime \
  --display-name='Naisa Cloud Run runtime' --project="$PROJECT_ID"
```

Run the following line by itself. Type the password at the prompt and press
**Enter**. The terminal hides what you type.

```bash
read -r -s -p 'PostgreSQL password for naisa: ' DB_PASSWORD
```

Then run this block to create the secret from the value you entered and grant
access to the Cloud Run runtime account.

```bash
printf '\n'
printf '%s' "$DB_PASSWORD" | gcloud secrets create naisa-db-password \
  --replication-policy=automatic --data-file=- --project="$PROJECT_ID"
unset DB_PASSWORD

gcloud secrets add-iam-policy-binding naisa-db-password \
  --member="serviceAccount:$RUNTIME_SA" \
  --role=roles/secretmanager.secretAccessor --condition=None \
  --project="$PROJECT_ID"
```

Next, find the default Cloud Build account.

```bash
gcloud builds get-default-service-account \
  --region="$REGION" --project="$PROJECT_ID"
```

Set `BUILD_SA` to the email shown above.

```bash
BUILD_SA='REPLACE_WITH_CLOUD_BUILD_ACCOUNT_EMAIL'

gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:$BUILD_SA" \
  --role=roles/cloudbuild.builds.builder --condition=None

gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:$BUILD_SA" --role=roles/run.admin --condition=None

gcloud iam service-accounts add-iam-policy-binding "$RUNTIME_SA" \
  --member="serviceAccount:$BUILD_SA" --role=roles/iam.serviceAccountUser \
  --condition=None --project="$PROJECT_ID"

gcloud iam service-accounts add-iam-policy-binding "$RUNTIME_SA" \
  --member="$DEPLOYER" --role=roles/iam.serviceAccountUser \
  --condition=None --project="$PROJECT_ID"
```

#### 5. Connect GitHub and deploy the API

1. In the project's Google Cloud console, open **Cloud Run → Connect repository
   → Cloud Build → Set up with Cloud Build** and connect the naisa repo. If the
   repo is missing, its GitHub owner or administrator must grant the Cloud Build
   app access to it.
2. Set **Branch** to `^main$`, **Build type** to **Java via Google Cloud's
   buildpacks**, and **Build context directory** to `server/`. Leave the
   entrypoint blank and save the build settings.
3. Set **Service name** to `naisa-api` and **Region** to `us-east4`. Choose
   **All** for ingress and **Allow public access**.
4. Under **Networking**, select **Connect to a VPC for outbound traffic** and
   **Send traffic directly to a VPC**. Select `naisa-vpc`, subnet
   `naisa-run-egress`, and the option to route only private IP traffic through
   the VPC.
5. Under **Security**, choose the `naisa-run-runtime` service account. Under
   **Containers → Variables & Secrets**, keep the container port at `8080` and
   add these settings:

    - `SPRING_DATASOURCE_URL` = `jdbc:postgresql://10.150.0.10:5432/naisa`
    - `SPRING_DATASOURCE_USERNAME` = `naisa`
    - `API_ISSUEKEYS_ON` = `false` to disable public key issuance.
    - Under **Reference a secret**, set `SPRING_DATASOURCE_PASSWORD` to
      `naisa-db-password`. Select version `1` for a newly created secret.

6. Click **Create**. If the build or deploy fails, open and check the logs.

#### 6. Verify the service and hand it off

From **Cloud Shell**, get the service base URL.

```bash
SERVICE_URL=$(gcloud run services describe "$SERVICE" \
  --region="$REGION" --project="$PROJECT_ID" --format='value(status.url)')
NAISA_API_BASE="$SERVICE_URL/v1"

printf '%s\n' "$NAISA_API_BASE"
curl -i "$NAISA_API_BASE/health"
```

Expect `204 No Content`. This checks that the API responds. To check access to
PostgreSQL, use a key from the database operator and run a read command such as
`show` against an existing venue. Use the service URL without `/v1` for the
Python client.
[Client setup](../../client/README.md#connect-to-the-cloud-service)

With `API_ISSUEKEYS_ON=false`, `POST /v1/clients` returns
`404 request.not_found`. When issuance is enabled, a successful request creates
a client in PostgreSQL and returns its key with `201 Created`.

#### 7. Load the NYC venue catalog

After Flyway creates the tables, use
[the catalog seed](../../deploy/seed-nyc-venues.sql) to populate a database for
the demo. The script loads NYC venues and sports, along with example prices and
hours. It uses the existing database contents to avoid duplicates and preserve
recorded prices and hours.

From the repository root in Cloud Shell, use the deployment variables from step
1 and stream the SQL to `psql` on the PostgreSQL VM.

```bash
gcloud compute ssh "$VM" --zone="$ZONE" --project="$PROJECT_ID" \
  --tunnel-through-iap --ssh-flag=-T \
  --command='sudo -u postgres psql -X -v ON_ERROR_STOP=1 -d naisa' \
  < deploy/seed-nyc-venues.sql
```

The script prints the venue count and the sport IDs. Use the IDs from the target
database in client requests. This import runs after Flyway applies the schema
migrations from `db/migration` during startup.
