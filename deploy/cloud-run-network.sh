#!/usr/bin/env bash
set -euo pipefail

usage='Usage: bash deploy/cloud-run-network.sh PROJECT VM ZONE SUBNET_CIDR [SERVICE SECRET:VERSION]
Run this from Cloud Shell with gcloud and jq. Use an unused private /26 subnet.
With four arguments, prepare the network for a new Cloud Run service.
Supply SERVICE and a pinned Secret Manager version to configure an existing
Cloud Run service. Its runtime account must have access to the secret.'

if [[ $# -eq 1 && $1 == --help ]]; then
  printf '%s\n' "$usage"
  exit 0
fi
if [[ $# -ne 4 && $# -ne 6 ]]; then
  printf '%s\n' "$usage" >&2
  exit 2
fi
command -v jq > /dev/null

project=$1
vm=$2
zone=$3
subnet_cidr=$4
if [[ $subnet_cidr != */26 ]]; then
  printf 'Specify a dedicated /26 subnet for Cloud Run.\n' >&2
  exit 2
fi
region=${zone%-*}
subnet=naisa-run-egress
tag=naisa-postgres
gcloud_project=(gcloud --project="$project")

vm_details=$("${gcloud_project[@]}" compute instances describe "$vm" --zone="$zone" \
  --format='value(networkInterfaces[0].networkIP,networkInterfaces[0].network.basename())')
read -r vm_ip network <<< "$vm_details"
if [[ -z $vm_ip || -z $network ]]; then
  printf 'No IPv4 address or VPC was found for %s.\n' "$vm" >&2
  exit 1
fi
jdbc_url="jdbc:postgresql://$vm_ip:5432/naisa"

if [[ $# -eq 6 ]]; then
  if [[ ! $6 =~ ^[a-zA-Z0-9_-]+:[1-9][0-9]*$ ]]; then
    printf 'Specify a numbered secret version, such as naisa-db-password:1.\n' >&2
    exit 2
  fi
  "${gcloud_project[@]}" run services describe "$5" --region="$region" > /dev/null
fi

existing_subnet=$("${gcloud_project[@]}" compute networks subnets list --regions="$region" \
  --filter="name=$subnet" --format='value(network.basename(),ipCidrRange)')
if [[ -z $existing_subnet ]]; then
  "${gcloud_project[@]}" compute networks subnets create "$subnet" \
    --network="$network" --region="$region" --range="$subnet_cidr"
else
  read -r existing_network existing_cidr <<< "$existing_subnet"
  if [[ $existing_network != "$network" || $existing_cidr != "$subnet_cidr" ]]; then
    printf 'The existing %s subnet has a different VPC or CIDR.\n' "$subnet" >&2
    exit 1
  fi
fi

ensure_firewall_rule() {
  local name=$1 action=$2 effect=$3 priority=$4 source_range=$5 rule
  rule=$("${gcloud_project[@]}" compute firewall-rules list \
    --filter="name=$name" --format=json)
  if [[ $rule == '[]' ]]; then
    "${gcloud_project[@]}" compute firewall-rules create "$name" --network="$network" \
      --direction=INGRESS --priority="$priority" --action="$action" --rules=tcp:5432 \
      --source-ranges="$source_range" --target-tags="$tag"
  elif ! jq -e --arg network "$network" --arg tag "$tag" --arg source "$source_range" \
    --arg effect "$effect" --argjson priority "$priority" '
    length == 1 and (.[0] |
      (.network | endswith("/networks/" + $network)) and .direction == "INGRESS"
      and .priority == $priority and (.disabled != true) and .targetTags == [$tag]
      and .sourceRanges == [$source] and (.sourceTags // []) == []
      and (.sourceServiceAccounts // []) == [] and (.destinationRanges // []) == []
      and .[$effect] == [{"IPProtocol": "tcp", "ports": ["5432"]}])
  ' <<< "$rule" > /dev/null; then
    printf 'The existing firewall rule %s differs from the required rule.\n' "$name" >&2
    exit 1
  fi
}

# Add the tag after both rules exist, so the default VPC rule cannot widen access.
ensure_firewall_rule naisa-postgres-allow-run ALLOW allowed 900 "$subnet_cidr"
ensure_firewall_rule naisa-postgres-deny-other DENY denied 910 0.0.0.0/0
"${gcloud_project[@]}" compute instances add-tags "$vm" --zone="$zone" --tags="$tag"

if [[ $# -eq 6 ]]; then
  "${gcloud_project[@]}" run services update "$5" --region="$region" --port=8080 \
    --network="$network" --subnet="$subnet" --vpc-egress=private-ranges-only \
    --update-env-vars="SPRING_DATASOURCE_URL=$jdbc_url,SPRING_DATASOURCE_USERNAME=naisa" \
    --update-secrets="SPRING_DATASOURCE_PASSWORD=$6"
else
  printf 'Cloud Run region: %s\n' "$region"
  printf 'Direct VPC egress: %s / %s, private ranges only\n' "$network" "$subnet"
  printf 'SPRING_DATASOURCE_URL=%s\nSPRING_DATASOURCE_USERNAME=naisa\n' "$jdbc_url"
  printf 'Set SPRING_DATASOURCE_PASSWORD to the Secret Manager reference in Cloud Run.\n'
fi
