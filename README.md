# Naisa

> This repository contains the team project for the **COMS 4156 Advanced
> Software Engineering** course at Columbia University. Team members include
> James Chen, Vincent Lai, Andrew Hsu, and Emily Wang.

We organize all documentation as Markdown files in `docs`. Documentation for the
service, which is written mostly in Java, is in `docs/server`.

Each HTTP API endpoint has its own document.

- [Issue Key](./docs/server/endpoints/issue-key.md)
- [Search Venues](./docs/server/endpoints/search-venues.md)
- [Get Venue](./docs/server/endpoints/get-venue.md)
- [Search Alternatives](./docs/server/endpoints/search-alternatives.md)
- [Compare Venues](./docs/server/endpoints/compare-venues.md)
- [Report Crowd](./docs/server/endpoints/report-crowd.md)
- [Get Crowd Status](./docs/server/endpoints/get-crowd-status.md)
- [Create Venue](./docs/server/endpoints/create-venue.md)
- [Rate Venue](./docs/server/endpoints/rate-venue.md)

## Testing Documentation

- [Compare Venues](./docs/server/testing/compare-venues.md)
- [Create Venue](./docs/server/testing/create-venue.md)
- [Get Crowd Status](./docs/server/testing/get-crowd-status.md)
- [Rate Venue](./docs/server/testing/rate-venue.md)
- [Report Crowd](./docs/server/testing/report-crowd.md)
- [Database and Seeders](./docs/server/testing/database-and-seeders.md)
- [Get Venue (stress test)](/docs/server/testing/stress/get-venue.md)

## Run and test

- [Client setup, desktop GUI, mentor demo, and end-to-end checks](client/README.md)
- [API contracts and test documentation](docs/server/README.md)
- [Cloud Run and PostgreSQL deployment](docs/server/deployment.md)
- [Team task tracker (GitHub Issues)](https://github.com/TypingHare/naisa/issues)
- [Second iteration AI usage](submissions/t4/AI-usage.md)
- [Second iteration test and style reports](submissions/t4/reports/README.md)

The [CI workflow](.github/workflows/ci.yml) runs on pull requests and `v*`
release tag pushes. It uses Java 21 and PostgreSQL 17, builds and starts the
packaged service, checks `/v1/health` and `/v1/clients`, then runs unit and
integration tests. To run the same checks locally, configure
[test PostgreSQL](docs/server/database.md) and run these commands from
`server/`.

```sh
./mvnw -DskipTests package
make lint
make spotbugs-new-findings
make test
make coverage
```

The style checks use Checkstyle with `server/.checkstyle.xml` and PMD with
`server/.pmd/ruleset.xml`. The static analysis check uses SpotBugs.
[Static analysis setup](docs/server/development.md#static-bug-analysis)

JaCoCo writes the full test report to `server/target/site/jacoco/index.html`.

## Changes from the proposal

See the [original proposal](submissions/t1/proposal.md).

- Venue search takes coordinates and requires each player to be within the
  distance limit. A group can use the same search as a single player. The
  service checks opening hours.
- Search returns an empty list when nothing matches. The alternatives endpoint
  lets clients select which constraints can change before they get suggestions.
- Venue details use a venue ID because names can refer to multiple venues.
- Comparison uses current opening status and recent crowd reports to help users
  choose a venue for an immediate visit. For a future visit, search checks the
  opening hours at the requested date and time. Comparison gives separate
  rankings for distance, price, and crowd level. The client `plan` command and
  Pickup Squad Organizer desktop GUI (`gui`) add client-owned features on top of
  the API: saved local squad rosters, combined scoring with user-chosen weights
  plus travel fairness spread and review ratings, automatic alternatives
  fallback, local game scheduling with per-player cost-split invites, and
  bookmarked favorite venues.
- Crowd reports use the database time and keep each submission. Crowd status
  counts only the latest eligible report per client and user. This release omits
  historical estimates and confidence scores because sparse reports can make
  both misleading. The service gives the report count and the time of the most
  recent report. It returns `UNKNOWN` when there are no eligible reports.
- The final service also accepts venue submissions (including an optional
  initial sport offering via `sportId`, `hourlyPrice`, `isIndoor`, and
  `hasLighting`) and venue reviews. The documentation for them can be found
  [here](docs/server/endpoints/rate-venue.md) and
  [here](docs/server/endpoints/create-venue.md).

## Third-party code

The
[Apache Maven Wrapper](https://github.com/apache/maven-wrapper/tree/maven-wrapper-3.3.4)
provides `server/mvnw`, `server/mvnw.cmd`, and the wrapper configuration in
`server/.mvn/wrapper/`. Maven and pip install the declared dependencies from
[`server/pom.xml`](server/pom.xml) and
[`client/requirements.txt`](client/requirements.txt).