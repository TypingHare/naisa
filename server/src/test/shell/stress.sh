#!/usr/bin/env bash

# ------------------------------------------------------------------------------
# Created by James Chen at Dec 2, 2026
#
# This script runs the stress test script (src/test/js/stress.js) using K6. The
# date it uses is exactly tomorrow of when the script is executed.
#
# The `stress_test` function starts the service with "test" profile activated,
# runs the stress test, and finally stops the service.
#
# The reports are saved to `reports/stress`.
#
# There are four test cases, exhausting combinations of:
#   (1) whether or not use client cache, and
#   (2) set up 2 or 4 connections in the database connection pool
#
# More specifically:
#
#   (1) `baseline.txt`: stress test with no client cache and 2 connections.
#   (2) `use_client_cache_cps_2`: stress test with client cache and 2
#       connections.
#   (3) `no_client_cache_cps_4`: stress test with no client cache and 4
#       connections.
#   (4) `use_client_cache_cps_4`: stress test with client cache and 4
#       connections.
# ------------------------------------------------------------------------------

set -euo pipefail

report_dir="reports/stress"
stress_test_script="src/test/js/stress.js"

mkdir -p "$report_dir"
export TZ=America/New_York
export API_KEY="9JenCwWSxS4JlVF3lGMXAfqe3ykVoTMPbVpm"
tomorrow=$(date -d tomorrow +%F 2>/dev/null || date -v+1d +%F)

stress_test() (
    name=$1
    export CACHE_CLIENT_ON="$2"
    export SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE="$3"
    export SPRING_DATASOURCE_HIKARI_MINIMUMIDLE="$3"

    ./mvnw -q compile spring-boot:start -Dspring-boot.run.profiles=test
    trap './mvnw -q spring-boot:stop' EXIT

    BASE_URL=http://localhost:8080 API_KEY="$API_KEY" SEARCH_DATE="$tomorrow" \
        k6 run --no-color "$stress_test_script" 2>&1 |
        tee "$report_dir/$name.txt"
)

stress_test baseline false 2
stress_test use_client_cache_cps_2 true 2
stress_test no_client_cache_cps_4 false 4
stress_test use_client_cache_cps_4 true 4
