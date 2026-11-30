#!/usr/bin/env bash
set -euo pipefail

usage='Usage: sudo bash deploy/postgres-vm.sh VM_PRIVATE_IPV4 CLOUD_RUN_SUBNET_CIDR
Run on the Ubuntu VM with PostgreSQL 18 installed. Use a private IPv4 address
assigned to the VM and the CIDR of the dedicated Cloud Run subnet.'

if [[ $# -eq 1 && $1 == --help ]]; then
  printf '%s\n' "$usage"
  exit 0
fi
if [[ $# -ne 2 || $EUID -ne 0 ]]; then
  printf '%s\n' "$usage" >&2
  exit 2
fi

vm_ip=$1
subnet_cidr=$2

python3 - "$vm_ip" "$subnet_cidr" <<'PY'
import ipaddress
import sys

try:
    vm_ip = ipaddress.IPv4Address(sys.argv[1])
    subnet = ipaddress.IPv4Network(sys.argv[2])
except ValueError as error:
    sys.exit(str(error))

private_ranges = ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")
if not any(vm_ip in ipaddress.IPv4Network(network) for network in private_ranges):
    sys.exit("The VM must use a private IPv4 address.")
if subnet.prefixlen != 26 or not any(
    subnet.subnet_of(ipaddress.IPv4Network(network)) for network in private_ranges
):
    sys.exit("The Cloud Run subnet must be a private IPv4 /26 range.")
if vm_ip in subnet:
    sys.exit("The VM and Cloud Run must use separate subnets.")
PY

if ! ip -o -4 addr show | awk -v selected="$vm_ip" '
    { split($4, address, "/"); if (address[1] == selected) found = 1 }
    END { exit !found }
'; then
  printf 'The address %s is not assigned to this VM.\n' "$vm_ip" >&2
  exit 1
fi

systemctl enable --now postgresql
db_connection=(-h /var/run/postgresql -p 5432)
psql_admin=(runuser -u postgres -- psql "${db_connection[@]}" -d postgres -XAtq -v ON_ERROR_STOP=1)

role_exists=$("${psql_admin[@]}" -c "SELECT 1 FROM pg_roles WHERE rolname = 'naisa'")
if [[ -z $role_exists ]]; then
  runuser -u postgres -- createuser "${db_connection[@]}" --pwprompt naisa
fi

db_owner=$("${psql_admin[@]}" -c \
  "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = 'naisa'")
if [[ -z $db_owner ]]; then
  runuser -u postgres -- createdb "${db_connection[@]}" --owner=naisa naisa
elif [[ $db_owner != naisa ]]; then
  printf 'The existing naisa database belongs to %s. Check its ownership first.\n' "$db_owner" >&2
  exit 1
fi

hba_file=$("${psql_admin[@]}" -c 'SHOW hba_file')
rule="host naisa naisa $subnet_cidr scram-sha-256 # naisa-cloud-run"
if ! grep -Fxq -- "$rule" "$hba_file"; then
  sed -i --follow-symlinks -e "1i\\$rule" -e '/ # naisa-cloud-run$/d' "$hba_file"
fi

hba_errors=$("${psql_admin[@]}" -c 'SELECT count(*) FROM pg_hba_file_rules WHERE error IS NOT NULL')
if [[ $hba_errors != 0 ]]; then
  printf 'Fix the errors in %s before applying the PostgreSQL configuration.\n' "$hba_file" >&2
  exit 1
fi

listen_addresses="localhost,$vm_ip"
current_addresses=$("${psql_admin[@]}" -c 'SHOW listen_addresses')
if [[ $current_addresses == "$listen_addresses" ]]; then
  "${psql_admin[@]}" -c 'SELECT pg_reload_conf()' > /dev/null
else
  "${psql_admin[@]}" -c "ALTER SYSTEM SET listen_addresses = '$listen_addresses'"
  systemctl restart postgresql
fi
pg_isready -h "$vm_ip" -p 5432 -d naisa
