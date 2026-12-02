### Run the API with NYC venue data on your laptop

Start Docker Desktop and install JDK 21 or later. From the repository root, run
these commands in a Bash-compatible terminal. The database uses port `55432` on
your laptop.

```bash
docker run --rm -d --name naisa-seed-local \
  -p 127.0.0.1:55432:5432 \
  -e POSTGRES_DB=naisa -e POSTGRES_USER=naisa \
  -e POSTGRES_PASSWORD=naisa-local-test postgres:18

docker exec naisa-seed-local pg_isready -h 127.0.0.1 -U naisa -d naisa
```

If PostgreSQL reports `no response`, repeat the last command. When it reports
`accepting connections`, build and start the API in the same terminal. Flyway
creates the tables on startup.

```bash
cd server
./mvnw -DskipTests package && \
  SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:55432/naisa \
  SPRING_DATASOURCE_USERNAME=naisa \
  SPRING_DATASOURCE_PASSWORD=naisa-local-test \
  PORT=8080 java -jar target/demo-2026.1.jar
```

Open a second terminal at the repository root. Check for `204 No Content`, then
load the demo data and create a local API key.

```bash
curl -i http://localhost:8080/v1/health

docker exec -i naisa-seed-local psql -X -U naisa -d naisa \
  -v ON_ERROR_STOP=1 < deploy/seed-nyc-venues.sql

curl -fsS -X POST http://localhost:8080/v1/clients
```

In Postman, set `baseUrl` to `http://localhost:8080`. Use `data.apiKey` from the
last response as your Bearer token. Use the Tennis ID from the import output and
a future date in `YYYY-MM-DD` format.

1. Send `GET {{baseUrl}}/v1/venues` with the Tennis ID as `sportId`, the future
   date as `date`, `time=14:00`, `maxDistance=10`, and `budget=0`. Set
   `coordinates[0].latitude` to `40.7812` and `coordinates[0].longitude` to
   `-73.9665`.
2. Copy a `venueId` from the search results. Send
   `GET {{baseUrl}}/v1/venues/{{venueId}}` with that ID.
3. Send `GET {{baseUrl}}/v1/venues/alternatives` with the same search parameters
   and `allowedChanges=TIME,MAX_DISTANCE`.

To stop the API, press `Ctrl+C` in the first terminal. Run
`docker stop naisa-seed-local` to stop the database and delete its local data.

### Deployment on GCP

This document explains, step by step, how to reproduce the server deployment on
Google Cloud Platform (GCP).

Cloud Run runs the Spring Boot API and provides the base URL, and the PostgreSQL
database runs in a VM instance. Cloud Build provides easy continuous integration
of our API service after each merge to `main` in the repo.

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
curl -i -X POST "$NAISA_API_BASE/clients"
```

Check that the service was setup correctly. You should see `204 No Content` for
health and `201 Created` for key issuance. The second request creates a client
in PostgreSQL and returns its API key. That key can be used to test from a
device outside of the GCP project.

##### Optional demo venue data

After the first Cloud Run revision starts and Flyway creates the tables, run
this from the repository root in **Cloud Shell** to load
[108 NYC venues](../../deploy/seed-nyc-venues.sql). The seed includes 25 sports
and 21 venues with tennis. Each park record represents one property. Its
facilities can be at different locations from the venue's map point. The seed
lists three tennis centers separately and uses their indoor courts for tennis.

The demo uses daily hours from 09:00 to 20:00 New York time and a $0 price for
park offerings. The tennis centers use example weekday rates for one hour on an
indoor court. Check each venue for actual fees, permits, hours, seasons, and
closures.

```bash
gcloud compute ssh "$VM" --zone="$ZONE" --project="$PROJECT_ID" \
  --tunnel-through-iap --ssh-flag=-T \
  --command='sudo -u postgres psql -X -v ON_ERROR_STOP=1 -d naisa' \
  < deploy/seed-nyc-venues.sql
```

The script prints the sport IDs. Use one as `sportId` in a venue search. You can
run the command again on the same database or on another VM after Flyway creates
its tables. A repeat import keeps existing prices and hours and fills in missing
lighting when the source records agree.

#### 7. Automate venue imports

The [venue import build](../../deploy/cloudbuild-venues.yaml) tests the SQL
against a temporary PostgreSQL database before it publishes the import image. It
then creates and runs one Cloud Run job for that build. The job uses the same
private subnet, runtime account, and database secret as the API. Cloud Build
waits for the job to finish and reports a failed import as a failed build.

Use the Cloud Build account from the existing API trigger as `BUILD_SA`. In
Cloud Shell, use the project, region, VM name, and zone from step 1. Set
`DB_SECRET` to the same secret and version that the API uses.

```bash
DB_SECRET='naisa-db-password:1'
read -r VM_IP NETWORK <<< "$(gcloud compute instances describe "$VM" \
  --zone="$ZONE" --project="$PROJECT_ID" \
  --format='value(networkInterfaces[0].networkIP,networkInterfaces[0].network.basename())')"

gcloud artifacts repositories create naisa-venue-seed \
  --repository-format=docker --location="$REGION" --project="$PROJECT_ID"
```

If the build account needs Artifact Registry write access, grant it on this
repository.

```bash
gcloud artifacts repositories add-iam-policy-binding naisa-venue-seed \
  --location="$REGION" --project="$PROJECT_ID" \
  --member="serviceAccount:$BUILD_SA" --role=roles/artifactregistry.writer \
  --condition=None
```

Create a second trigger in the same location as the API trigger. The value below
is for the existing first-generation GitHub connection in `global`. This trigger
runs when a venue import file changes on `main`.

```bash
TRIGGER_REGION='global'
gcloud builds triggers create github --name=naisa-venue-cd \
  --region="$TRIGGER_REGION" --project="$PROJECT_ID" \
  --repo-owner=TypingHare --repo-name=naisa --branch-pattern='^main$' \
  --build-config=deploy/cloudbuild-venues.yaml \
  --included-files='deploy/seed-nyc-venues.sql,deploy/venue-seed.Dockerfile,deploy/check-venue-seed.sh,deploy/cloudbuild-venues.yaml' \
  --service-account="projects/$PROJECT_ID/serviceAccounts/$BUILD_SA" \
  --substitutions="_REGION=$REGION,_NETWORK=$NETWORK,_DB_HOST=$VM_IP,_DB_SECRET=$DB_SECRET"
```

If you create the trigger after the venue files reach `main`, run it once from
the **Cloud Build → Triggers** page and select `main`. Check the build result in
**Cloud Build → History**. Open the `naisa-seed-<build-id>` execution in **Cloud
Run → Jobs** to see the import counts. On a database that already has the same
seed, the venue insert count should be zero.

If a catalog update needs a new database migration, deploy the API with that
migration before you merge the catalog update.
