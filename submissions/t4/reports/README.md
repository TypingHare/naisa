# Second iteration verification

The December 7, 2026 service run used commit
`ea75a7c165d00bd98c23787df8128abcd2d898ca` with the added unit and API tests.
The SHA-256 of `git diff ea75a7c -- server/src/main server/src/test` was
`4aae06a1f3cf68546cc63867af904b29435f0d9851205dacea2d081ecdca2f4b`. The test
environment used Temurin 25, Maven Wrapper 3.9.16, and disposable PostgreSQL
18.7. GitHub CI uses Java 21 and PostgreSQL 17.

- **Service suite.** 406 passed, 0 failed, 0 skipped. JaCoCo covered 176 of 192
  branches (91.67%), up from 172 of 192 (89.58%) before the added tests.
  `VenueSearchService` covered all 42 branches. [JaCoCo XML](jacoco.xml) ·
  [Test partitions and integration scenarios](../../../docs/server/README.md#testing-documentation)
- **Style.** See the
  [release candidate style reports](#release-candidate-style).
- **Client rehearsal.** Three profiles used the same local server with key
  issuance disabled. The read commands, simultaneous report submissions, review
  updates, third-profile report, and validation checks passed.
  [Client checklist](../../../client/README.md#repeatable-end-to-end-checks)

The local reports predate the T4 release tag. Verify the server tree on the
final tag and rerun these checks if it changed. Record the GitHub Actions run
for the pushed release tag in this directory once the run finishes.

## Release candidate style

The December 7, 2026 style run used commit `6d9d310` with the Spotless
formatting changes. The SHA-256 of
`git diff 6d9d310 -- server/src/main server/src/test` was
`df811d655fb48de85bdaa1a6d4fbc46c5304ed01b7407916463e413beb7760ca`. Spotless
passed, Checkstyle reported zero violations across 87 Java files, and PMD
reported zero violations. The Checkstyle report uses repository-relative paths.
[Checkstyle XML](checkstyle.xml) · [PMD XML](pmd.xml)

## Static bug analysis

The before and after scans used SpotBugs 4.10.5 with maximum effort and all
confidence levels. Both scanned the full compiled service with no filters and
reported zero missing classes and zero analysis errors. The before scan used
commit `0ca7ec7181aa8fec84c005f14009863e5d443d9d`. The after scan included the
fixes. The reports use relative paths for the build directory and Maven cache.
[Before report, 24 findings](spotbugs-before.xml) ·
[After report, 17 findings](spotbugs-after.xml)

- Test startup checks the local PostgreSQL URL before opening a connection or
  running Flyway. The five regression cases failed before the fix and passed
  afterward. The maintenance connection now uses the configured loopback host,
  and JDBC quotes the database identifier.
- Request logging preserves the method text. Crowd status checks for reports
  directly, removes a redundant math operation, and removes the unused
  frequency-based implementation. Seeder startup reports missing priority as an
  illegal state.

The CI check passed on the fixed sources and rejected the original sources. It
uses the after report as the reviewed set of existing findings and fails on new
findings. The 17 entries retained in that report are:

- Ten constructor findings for Spring-managed dependency references. The
  receiving classes share those dependencies through injection.
- Two private `@Bean` methods called by Spring during test startup.
- Three explicit `RuntimeException` findings in the JavaBean helper. They
  preserve the helper's documented exception behavior.
- One `clone()` finding for the service exception factory. It constructs a fresh
  exception with the same code, message, and status.
- One dynamic SQL warning for test database creation. The test profile restricts
  it to a loopback connection, and JDBC quotes the identifier before either
  statement runs. PostgreSQL requires an identifier in these statements.

Regenerate the full report with `make spotbugs` from `server/`. Use
`make spotbugs-new-findings` to run the CI check. The full report includes the
reviewed findings so they remain visible.
