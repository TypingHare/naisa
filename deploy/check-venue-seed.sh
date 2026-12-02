#!/usr/bin/env bash
set -euo pipefail

image=${1:?Pass the venue seed image to test.}
cd "$(dirname "$0")/.."

container=$(docker run --detach --env POSTGRES_HOST_AUTH_METHOD=trust \
  --env POSTGRES_USER=naisa --env POSTGRES_DB=naisa postgres:18)
trap 'docker rm --force "$container" >/dev/null' EXIT

# Check TCP so the temporary server used during initialization cannot pass.
for attempt in {1..30}; do
  if docker exec "$container" pg_isready -h 127.0.0.1 -U naisa -d naisa; then
    break
  fi
  if [[ "$attempt" == 30 ]]; then
    docker logs "$container" >&2
    exit 1
  fi
  sleep 1
done

psql=(docker exec -i "$container" psql -X -U naisa -d naisa -v ON_ERROR_STOP=1)
while IFS= read -r migration; do
  "${psql[@]}" < "$migration"
done < <(printf '%s\n' server/src/main/resources/db/migration/V*.sql | sort -V)

load_seed=(docker run --rm --network="container:$container" \
  --env PGHOST=127.0.0.1 --env PGDATABASE=naisa --env PGUSER=naisa "$image")
counts_sql='SELECT (SELECT count(*) FROM venues), (SELECT count(*) FROM sports), (SELECT count(*) FROM venue_sports), (SELECT count(*) FROM opening_intervals);'

"${load_seed[@]}"
first_counts=$("${psql[@]}" -Atc "$counts_sql")
test "$first_counts" != '0|0|0|0'

"${load_seed[@]}"
test "$("${psql[@]}" -Atc "$counts_sql")" = "$first_counts"
printf 'Repeat import kept the same row counts (%s).\n' "$first_counts"
