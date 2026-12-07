# Database constraints and seeders: equivalence partitions

Partitions for PostgreSQL schema constraints, repositories, test database
startup, and deterministic seeders.

## Repository and schema integration tests (`DatabaseRepositoryTest`)

Executed against PostgreSQL with Flyway migrations `V1`–`V4` and
`repository-fixture.sql`:

| Area | Partition / Boundary | Expected | Test |
| --- | --- | --- | --- |
| `clients` | Generated UUID vs explicit key, unknown/duplicate key | Persists unique key; rejects duplicate | `#insertsAndRetrievesClientByKey`, `#rejectsDuplicateApiKey` |
| `venues` | `latitude` `-90`/`90` vs `-90.01`/`90.01`; `longitude` `-180`/`180` vs `-180.01`/`180.01`; bad `created_by_client_id` | Valid bounds succeed; invalid throws SQLSTATE `23514`/`23503` | `#acceptsValidSchemaBoundaries`, `#rejectsInvalidStoredValues` |
| `venues` lock | `findByIdForUpdate` missing ID; concurrent `FOR UPDATE NOWAIT` | Empty for missing; blocks until tx ends | `#lockingAMissingVenueReturnsEmpty`, `#holdsVenueLockUntilTransactionEnds` |
| `venue_sports` | `price` `0.00` vs `-0.01`; `has_lighting` `true`/`false`/`NULL`; duplicate `(venue_id, sport_id)` | Valid succeeds; invalid throws `23514`/`23505` | `#acceptsValidSchemaBoundaries`, `#rejectsInvalidStoredValues` |
| `venue_sports` queries | By venue, by sport, inclusive budget boundary (`12.49` vs `12.50`, `14.99` vs `15`), `findByVenueIdAndSportId` | Initializes associations, inclusive price match | `#listsOfferingsWithTheirSportsForOneVenue`, `#filtersOfferingsBySportAndInclusiveBudget`, `#findsOneOffering` |
| `opening_intervals` | Single/multi-venue lookup, empty ID list, invalid `day_of_week` | Returns matching rows; rejects `FUNDAY` (`23514`) | `#listsSplitOpeningHoursForOneVenue`, `#listsHoursForSelectedVenues`, `#rejectsInvalidStoredValues` |
| `reviews` schema | `rating` `1`/`5` vs `0`/`6`; duplicate `(client, user, venue, sport)` with NULL/non-NULL sport; `ON DELETE CASCADE` on offering | Valid succeeds; duplicate throws `23505`; cascade deletes sport review only | `#acceptsValidSchemaBoundaries`, `#rejectsInvalidStoredValues`, `#deletingVenueSportCascadesToSportSpecificReviewsOnly` |
| `reviews` queries | Exact scope lookup, `updated_at` trigger on update, `findByVenueIdOrderByUpdatedAtDescIdDesc` tie-break & update reorder | Latest `updated_at` first, then higher ID | `#findsOnlyTheExactReviewScope`, `#updatingReviewRefreshesOnlyItsUpdateTimestamp`, `#listsVenueReviewsByUpdatedAtDescThenIdDesc` |
| `crowd_reports` | Latest eligible report per reporter with cutoff boundaries (`120s` vs `121s`), invalid `crowd_level` | Respects cutoff & ID tie-break; rejects bad level | `#returnsEachReportersLatestEligibleReportInOrder`, `#rejectsInvalidStoredValues` |

## Seeder unit tests (`DatabaseSeederTest`, mocked repositories)

| Component | Partition / Boundary | Expected | Test |
| --- | --- | --- | --- |
| All 7 seeders | Same seed repeatable vs `seed + 1`; count `0`, `1`, `7`, `100`; `generateAndSeed(0)` & `(3)` | Deterministic output; `saveAll` matches batch | `#generatesRequestedCountReproducibly`, `#handlesEmptyAndSingleRowSeeds`, `#persistsGeneratedBatch` |
| `Client` & `Venue` | 100 generated clients & venues | Unique 36-char keys; NYC coordinates, valid client FK | `#generatesCredentialsAndVenuesOwnedByExistingClients` |
| `Sport` | 100 generated sports | Nonblank names ≤ 32 chars | `#keepsSportNamesWithinTheDatabaseLimit` |
| `VenueSport` | `0`, `1`, `3`, `7` venues/sports; capacity `v * s` vs `v * s + 1` | Distinct pairs, multi-sport/shared sports; throws at `capacity + 1` | `#sharesSportsAndOffersDifferentSportsAtOneVenue`, `#generatesEveryDistinctPairWithoutDuplicates` |
| `OpeningInterval` | Generated intervals | `opensAt < closesAt`, non-null day & venue | `#generatesOpeningTimesBeforeClosingTimes` |
| `Review` & `CrowdReport` | 100 generated rows | Both `sport == null` and valid `(venue, sport)` scopes; valid ratings `1..5` and crowd levels | `#generatesValidReviewScopesAndRatings`, `#generatesValidCrowdReportScopesAndLevels` |

## Test database configuration unit tests (`TestDatabaseConfigurationTest`)

| Partition | Expected | Test |
| --- | --- | --- |
| Non-`test` profile vs `test` profile | Hooks absent when `test` inactive | `#defaultProfileDoesNotRegisterTestDatabaseStartupHooks` |
| Default port `5432` vs custom `:5544` + username | Drops/recreates DB, then calls `flyway.migrate()` | `#recreatesTheConfiguredDatabaseBeforeMigrating` |
| Maintenance DB connection failure | Throws `IllegalStateException`, skips Flyway | `#skipsMigrationWhenDatabaseRecreationFails` |
| Default vs custom `seed`/`count`, missing `@Priority` | Runs seeders in `(priority, className)` order; rejects missing annotation | `#seedsInPriorityThenClassNameOrder`, `#rejectsAnUnprioritizedSeederBeforeAnyWrites` |
