# Get crowd status: equivalence partitions

Partitions for
[`GET /v1/venues/{venueId}/crowd-status`](../endpoints/get-crowd-status.md) and
the service methods behind it, with the tests that cover each one.

Test names are written as `Class.Nested#method[case]`. API tests are in
`server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests

All tests below are in `CrowdIntegrationTest.GetCrowdStatus`. Each test creates
its own venue, so only the reports sent in that test count.

### `venueId` (path)

| Partition                 | Valid? | Expected                        | Test                              |
| ------------------------- | ------ | ------------------------------- | --------------------------------- |
| Existing venue            | Yes    | 200                             | `#unknownWithoutReports`          |
| Positive ID with no venue | No     | 404 `venue.not_found`           | `#rejectsUnknownVenue`            |
| 0                         | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[0]`   |
| Negative                  | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[-1]`  |
| Not a number              | No     | 400 `request.invalid_parameter` | `#rejectsInvalidPathVenueId[abc]` |

### `sportId` (query, optional)

| Partition                      | Valid? | Expected                           | Test                          |
| ------------------------------ | ------ | ---------------------------------- | ----------------------------- |
| Missing                        | Yes    | Only venue-wide reports count      | `#sportReportsNeedSportId`    |
| Sport the venue offers         | Yes    | Venue-wide and sport reports count | `#sportReportsNeedSportId`    |
| Sport the venue does not offer | No     | 400 `venue.sport_not_offered`      | `#rejectsSportNotOffered`     |
| 0                              | No     | 400 `venue.sport_not_offered`      | `#rejectsInvalidSportId[0]`   |
| Negative                       | No     | 400 `venue.sport_not_offered`      | `#rejectsInvalidSportId[-1]`  |
| Not a number                   | No     | 400 `request.invalid_parameter`    | `#rejectsInvalidSportId[abc]` |

### Stored reports

| Partition                                     | Expected                             | Test                                                                                                   |
| --------------------------------------------- | ------------------------------------ | ------------------------------------------------------------------------------------------------------ |
| No recent reports                             | `UNKNOWN`, count 0, null level       | `#unknownWithoutReports`                                                                               |
| One report                                    | `LIVE`, count 1, that report's level | `#singleReport`                                                                                        |
| Several reports from the same client and user | Only the latest counts               | `#latestReportPerReporter`                                                                             |
| Same user name from two clients               | Counted as two reporters             | `#separatesClients`                                                                                    |
| Reports older than 120 minutes                | Ignored                              | Not reachable through the API because the database sets the report time; see `usesTwoHourCutoff` below |

Missing, malformed, or unknown API keys return 401 and are covered by
`ApiAuthorizationTest`.

## Unit tests

Tests are in `CrowdReportServiceTest`. The repository is mocked, so these tests
control each report's level, age, and sport.

### `CrowdReportService.getCrowdStatus(venueId, sportId)`

| Partition                             | Expected                                                  | Test                                                                |
| ------------------------------------- | --------------------------------------------------------- | ------------------------------------------------------------------- |
| Venue does not exist                  | Throws `venue.not_found`                                  | `GetCrowdStatus#rejectsUnknownVenue`                                |
| Venue does not offer the sport        | Throws `venue.sport_not_offered`                          | `GetCrowdStatus#rejectsSportNotOffered`                             |
| No reports                            | `UNKNOWN`, count 0, null level and time                   | `GetCrowdStatus#returnsUnknownWithoutReports`                       |
| One report                            | Score equals that level                                   | `CrowdStatusCalculation#singleReport`                               |
| Venue-wide and sport reports together | Venue-wide reports get half the weight                    | `CrowdStatusCalculation#venueWideReportsHaveHalfWeight`             |
| New report and 60-minute-old report   | The older report gets half the weight                     | `CrowdStatusCalculation#olderReportsHaveLessWeight`                 |
| Score 1.4 (just below .5)             | Rounds down to `LIGHT`                                    | `CrowdStatusCalculation#roundsToNearestLevel` (3 LIGHT, 2 MODERATE) |
| Score 1.5 (at .5)                     | Rounds up to `MODERATE`                                   | `CrowdStatusCalculation#roundsToNearestLevel` (1 LIGHT, 1 MODERATE) |
| Score 1.6 (just above .5)             | Rounds up to `MODERATE`                                   | `CrowdStatusCalculation#roundsToNearestLevel` (2 LIGHT, 3 MODERATE) |
| Several reports at different times    | `latestReportAt` is the newest one                        | `CrowdStatusCalculation#returnsLatestReportTime`                    |
| Report window                         | Asks the repository for reports from the last 120 minutes | `CrowdStatusCalculation#usesTwoHourCutoff`                          |
| Stored report with an invalid level   | Throws `crowd.invalid_crowd_level_string`                 | `CrowdStatusCalculation#rejectsInvalidStoredLevel`                  |

### `CrowdReportService.getCrowdLevelScore(level)`

| Partition                                      | Expected                                  | Test                                                   |
| ---------------------------------------------- | ----------------------------------------- | ------------------------------------------------------ |
| `EMPTY`, `LIGHT`, `MODERATE`, `BUSY`, `PACKED` | 0, 1, 2, 3, 4                             | `GetCrowdLevelScore#mapsValidLevels`                   |
| Lower case (`busy`)                            | Throws `crowd.invalid_crowd_level_string` | `GetCrowdLevelScore#rejectsInvalidLevels["busy"]`      |
| Empty or only spaces                           | Throws `crowd.invalid_crowd_level_string` | `GetCrowdLevelScore#rejectsInvalidLevels[""]`, `[" "]` |
| Unknown level (`LOUD`)                         | Throws `crowd.invalid_crowd_level_string` | `GetCrowdLevelScore#rejectsInvalidLevels["LOUD"]`      |
| Valid level with a leading space               | Throws `crowd.invalid_crowd_level_string` | `GetCrowdLevelScore#rejectsInvalidLevels[" BUSY"]`     |
| null                                           | Throws `crowd.invalid_crowd_level_string` | `GetCrowdLevelScore#rejectsInvalidLevels[null]`        |
