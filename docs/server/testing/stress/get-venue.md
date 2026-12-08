# Get Venue Stress Testing

> [!NOTE]
>
> This is the project's only stress test suite. It shows how we run stress tests
> in this project.

We stress test the `GET /v1/venues` endpoint using k6. The
[stress test script](../../../../server/src/test/js/stress.js) sends one
authenticated venue search request per iteration and reuses the same API key
throughout each run. Over three minutes, k6 ramps up from 2 to 10 requests per
second, then to 50, holds at 50 for one minute, and ramps down to zero. It
preallocates 30 virtual users (VUs) and can allocate up to 100 VUs to keep up
with the scheduled request rate.

We tested four configurations to compare how client caching and database
connection pool size affect latency.

1. Cache off, 2 connections (baseline)
2. Cache on, 2 connections
3. Cache off, 4 connections
4. Cache on, 4 connections

With k6 installed and the test database configured, run the following commands
from the repository root.

```sh
cd server
bash src/test/shell/stress.sh
```

For each configuration, the script starts the server with the `test` profile and
stops it after the run. The `test` profile recreates and seeds the test database
at startup. The script saves the k6 reports in `server/reports/stress`. To run a
single k6 test against a test server that's already running, use
`make run-stress-test` from `server`.

## Experiment and Results

We ran the experiment on a 2024 MacBook Pro with an Apple M4 chip. The table
shows latency across the full scenario for each configuration.

| Client cache   | Pool size | Mean latency | p95 latency |
| -------------- | --------- | ------------ | ----------- |
| Off (baseline) | 2         | 5.68 ms      | 9.55 ms     |
| On             | 2         | 5.60 ms      | 11.25 ms    |
| Off            | 4         | 5.96 ms      | 12.01 ms    |
| On             | 4         | 4.99 ms      | 9.69 ms     |

All four runs met the k6 thresholds for p95 latency below 500 ms, a request
failure rate below 1%, and zero dropped iterations. Each run completed 5,729
requests with zero failures. The baseline report showed an elapsed time of about
6 minutes and 54 seconds for the three-minute scenario, making its reported
average request rate difficult to compare with those of the other runs.

With the cache enabled, mean latency was 1.4% lower with two connections and
16.3% lower with four connections. Reusing the same API key allows the service
to avoid repeated client lookups when the cache is enabled. The p95 latency
results were mixed. With two connections, p95 latency rose from 9.55 to 11.25
ms. With four connections, it fell from 12.01 to 9.69 ms.

Increasing the pool size from two to four connections raised mean latency from
5.68 to 5.96 ms with the cache disabled and lowered it from 5.60 to 4.99 ms with
the cache enabled. A larger pool can reduce latency when requests have to wait
for a connection. In this experiment, k6 reported at most one active VU in each
run, suggesting little concurrent demand for connections. With one run per
configuration and no measurements of connection wait time, we cannot isolate the
effect of pool size.
