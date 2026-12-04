# Report crowd: equivalence partitions

Partitions for
[`POST /v1/venues/{venueId}/crowd-reports`](../endpoints/report-crowd.md) and
the service method behind it, with the tests that cover each one.

Test names are written as `Class.Nested#method[case]`. API tests are in
`server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests

All tests below are in `CrowdIntegrationTest.ReportCrowd`. Each test creates its
own venue, and reports are sent with the API keys of two seeded clients.

### `venueId` (path)

| Partition                 | Valid? | Expected                        | Test                              |
| ------------------------- | ------ | ------------------------------- | --------------------------------- |
| Existing venue            | Yes    | 201                             | `#createsVenueWideReport`         |
| Positive ID with no venue | No     | 404 `venue.not_found`           | `#rejectsUnknownVenue`            |
| 0                         | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[0]`   |
| Negative                  | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[-1]`  |
| Not a number              | No     | 400 `request.invalid_parameter` | `#rejectsInvalidPathVenueId[abc]` |

### `externalUserId` (body, required, not blank, at most 128 characters)

| Partition                   | Valid? | Expected                        | Test                                                      |
| --------------------------- | ------ | ------------------------------- | --------------------------------------------------------- |
| Length 1 (lower boundary)   | Yes    | 201                             | `#acceptsUserIdBoundaries[1]`                             |
| Length 2–127                | Yes    | 201                             | `#createsVenueWideReport`                                 |
| Length 128 (upper boundary) | Yes    | 201                             | `#acceptsUserIdBoundaries[128]`                           |
| Length 129 (just above)     | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[externalUserId of 129 characters]` |
| Empty                       | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[empty externalUserId]`             |
| Only spaces                 | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[blank externalUserId]`             |
| Missing                     | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[missing externalUserId]`           |

### `crowdLevel` (body, required)

| Partition                             | Valid? | Expected                        | Test                                                                                                |
| ------------------------------------- | ------ | ------------------------------- | --------------------------------------------------------------------------------------------------- |
| One of the five levels, in upper case | Yes    | 201                             | `#createsVenueWideReport` (BUSY), `#createsSportReport` (LIGHT), `#acceptsUserIdBoundaries` (EMPTY) |
| Valid level in lower case             | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[lower-case crowdLevel]`                                                      |
| Unknown level                         | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[unknown crowdLevel]`                                                         |
| Missing                               | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[missing crowdLevel]`                                                         |

### `sportId` (body, optional)

| Partition                      | Valid? | Expected                        | Test                                      |
| ------------------------------ | ------ | ------------------------------- | ----------------------------------------- |
| Missing (venue-wide report)    | Yes    | 201                             | `#createsVenueWideReport`                 |
| Sport the venue offers         | Yes    | 201                             | `#createsSportReport`                     |
| Sport the venue does not offer | No     | 400 `venue.sport_not_offered`   | `#rejectsSportNotOffered`                 |
| 0                              | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[sportId of 0]`     |
| Negative                       | No     | 400 `request.validation_failed` | `#rejectsInvalidFields[negative sportId]` |

### Request body and client

| Partition                              | Valid? | Expected                   | Test                                                   |
| -------------------------------------- | ------ | -------------------------- | ------------------------------------------------------ |
| Body that is not valid JSON            | No     | 400 `request.invalid_body` | `#rejectsUnreadableJson`                               |
| Same user name from two clients        | Yes    | Counted as two reporters   | `CrowdIntegrationTest.GetCrowdStatus#separatesClients` |
| Missing, malformed, or unknown API key | No     | 401                        | `ApiAuthorizationTest` (route listed in `Routes`)      |

## Unit tests

### `CrowdReportService.reportCrowd(client, venueId, request)`

Field validation happens in the controller, so these tests cover what the
service does with a valid request. Tests are in
`CrowdReportServiceTest.ReportCrowd`.

| Partition                      | Expected                                               | Test                      |
| ------------------------------ | ------------------------------------------------------ | ------------------------- |
| Venue exists, no sport         | Saves a report with no sport, for this client and user | `#savesVenueWideReport`   |
| Venue exists, offered sport    | Saves the report with the sport                        | `#savesSportReport`       |
| Venue does not exist           | Throws `venue.not_found`, saves nothing                | `#rejectsUnknownVenue`    |
| Venue does not offer the sport | Throws `venue.sport_not_offered`, saves nothing        | `#rejectsSportNotOffered` |
