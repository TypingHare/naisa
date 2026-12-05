# Compare venues: equivalence partitions

Partitions for [`GET /v1/venues/comparison`](../endpoints/compare-venues.md) and
the service methods behind it, with the tests that cover each one.

Test names are written as `Class.Nested#method[case]`. API tests are in
`server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests

All tests below are in `VenueComparisonIntegrationTest`. Each test creates five
venues that offer the same sport. Each venue is about 1 km farther and $10
cheaper than the one before it.

### `venueIds` (query, required, 2–5 distinct positive IDs)

| Partition                   | Valid? | Expected                        | Test                                                          |
| --------------------------- | ------ | ------------------------------- | ------------------------------------------------------------- |
| 2 IDs (lower boundary)      | Yes    | 200                             | `#comparesTwoVenues`                                          |
| 3–4 IDs                     | Yes    | 200                             | `#picksLeastCrowded` (3 IDs)                                  |
| 5 IDs (upper boundary)      | Yes    | 200                             | `#comparesFiveVenues`                                         |
| 1 ID (just below)           | No     | 400 `request.validation_failed` | `#rejectsTooFewOrTooMany`                                     |
| 6 IDs (just above)          | No     | 400 `request.validation_failed` | `#rejectsTooFewOrTooMany`                                     |
| Duplicate IDs               | No     | 400 `request.validation_failed` | `#rejectsDuplicateIds`                                        |
| An ID of 0                  | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[venue ID of 0]`         |
| A negative ID               | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[negative venue ID]`     |
| An ID that is not a number  | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[venue ID not a number]` |
| A positive ID with no venue | No     | 404 `venue.not_found`           | `#rejectsUnknownVenue`                                        |
| Missing                     | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[missing venueIds]`      |

### `sportId` (query, required, positive)

| Partition                    | Valid? | Expected                        | Test                                                         |
| ---------------------------- | ------ | ------------------------------- | ------------------------------------------------------------ |
| Sport every venue offers     | Yes    | 200                             | `#comparesTwoVenues`                                         |
| Sport that does not exist    | No     | 404 `sport.not_found`           | `#rejectsUnknownSport`                                       |
| Sport a venue does not offer | No     | 400 `venue.sport_not_offered`   | `#rejectsSportNotOffered`                                    |
| 0                            | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[sportId of 0]`         |
| Negative                     | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[negative sportId]`     |
| Not a number                 | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[sportId not a number]` |
| Missing                      | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[missing sportId]`      |

### `latitude` (query, required, -90 to 90)

| Partition                    | Valid? | Expected                        | Test                                                          |
| ---------------------------- | ------ | ------------------------------- | ------------------------------------------------------------- |
| Between the limits           | Yes    | 200                             | `#comparesTwoVenues`                                          |
| 90 and -90 (boundaries)      | Yes    | 200                             | `#checksCoordinateLimits[90, 0]`, `[-90, 0]`                  |
| 90.1 and -90.1 (just beyond) | No     | 400                             | `#checksCoordinateLimits[90.1, 0]`, `[-90.1, 0]`              |
| Not a number                 | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[latitude not a number]` |
| Missing                      | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[missing latitude]`      |

### `longitude` (query, required, -180 to 180)

| Partition                      | Valid? | Expected                        | Test                                                      |
| ------------------------------ | ------ | ------------------------------- | --------------------------------------------------------- |
| Between the limits             | Yes    | 200                             | `#comparesTwoVenues`                                      |
| 180 and -180 (boundaries)      | Yes    | 200                             | `#checksCoordinateLimits[0, 180]`, `[0, -180]`            |
| 180.1 and -180.1 (just beyond) | No     | 400                             | `#checksCoordinateLimits[0, 180.1]`, `[0, -180.1]`        |
| Missing                        | No     | 400 `request.validation_failed` | `#rejectsMissingOrMalformedParameters[missing longitude]` |

A non-numeric longitude takes the same path as a non-numeric latitude, so it is
not tested separately.

### Rankings

| Partition                                    | Expected                                                            | Test                                        |
| -------------------------------------------- | ------------------------------------------------------------------- | ------------------------------------------- |
| Venues at different distances and prices     | Nearest and cheapest lists start with the right venue               | `#comparesTwoVenues`, `#comparesFiveVenues` |
| Some venues have crowd reports, one does not | Least-crowded list has only the reported venues, lowest score first | `#picksLeastCrowded`                        |

Missing, malformed, or unknown API keys return 401 and are covered by
`ApiAuthorizationTest`.

## Unit tests

Tests are in `VenueComparisonServiceTest`. Repositories and `CrowdReportService`
are mocked, so each venue's location, price, hours, and crowd level are fixed.

### `VenueComparisonService.compare(request)`

| Partition                                     | Expected                                                            | Test                                              |
| --------------------------------------------- | ------------------------------------------------------------------- | ------------------------------------------------- |
| Venues with different distances and prices    | Details keep request order; IDs are ranked by distance and by price | `DistanceAndPrice#preservesVenueOrderAndRanksIds` |
| Two venues with the same price                | Lower ID first                                                      | `DistanceAndPrice#breaksPriceTieWithLowestId`     |
| Some venues with no crowd level               | Left out of the least-crowded list                                  | `CrowdLevel#skipsUnknownVenues`                   |
| Two venues with the same crowd level          | Lower ID first                                                      | `CrowdLevel#breaksCrowdTieWithLowestId`           |
| No venue has a crowd level                    | Empty least-crowded list                                            | `CrowdLevel#returnsEmptyRankingWhenAllUnknown`    |
| Open venue, closed venue, venue with no hours | `openNow` is true, false, false                                     | `OpeningStatus#reportsOpeningStatus`              |
| Duplicate IDs                                 | Throws `request.validation_failed`                                  | `Errors#rejectsDuplicateIds`                      |
| Sport does not exist                          | Throws `sport.not_found`                                            | `Errors#rejectsUnknownSport`                      |
| A venue does not exist                        | Throws `venue.not_found`                                            | `Errors#rejectsUnknownVenue`                      |
| A venue does not offer the sport              | Throws `venue.sport_not_offered`                                    | `Errors#rejectsSportNotOffered`                   |

Two venues at the same distance are not tested separately. All three rankings
use the same tie-breaking code, which the price and crowd tie tests cover.

### `VenueService.isOpenAt(intervals, time)`

Used for `openNow`. Tests are in `VenueComparisonServiceTest.IsOpenAt`.

| Partition                                               | Expected                                | Test                                            |
| ------------------------------------------------------- | --------------------------------------- | ----------------------------------------------- |
| Daytime interval: one minute before opening, at opening | Closed, open                            | `#checksDaytimeBoundaries` (8:59, 9:00)         |
| Daytime interval: one minute before closing, at closing | Open, closed                            | `#checksDaytimeBoundaries` (16:59, 17:00)       |
| Opening time equals closing time (24 hours)             | Open for 24 hours from the opening time | `#checksTwentyFourHourInterval`                 |
| Overnight interval after midnight                       | Open until closing, then closed         | `#checksOvernightAfterMidnight` (1:59, 2:00)    |
| Overnight interval before midnight                      | Closed before opening, then open        | `#checksOvernightBeforeMidnight` (21:59, 22:00) |
| Interval on a different day                             | Closed                                  | `#ignoresOtherDays`                             |
