# Create venue: equivalence partitions

Partitions for [`POST /v1/venues`](../endpoints/create-venue.md) and
`VenueService.addVenue`, mapped to the tests that verify each case.

Test names use `Class.Nested#method[case]`. API tests are in
`server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests

Tests below are in `VenueSubmissionIntegrationTest.AddVenue` (rolled back per
test) and `ApiAuthorizationTest`.

### `name` (body, required, nonblank, 1–255 characters)

| Partition                     | Valid? | Expected                        | Test                                                     |
| ----------------------------- | ------ | ------------------------------- | -------------------------------------------------------- |
| Length 1 (lower boundary)     | Yes    | 201                             | `#acceptsValidBoundaries[name length 1]`                 |
| Length 255 (upper boundary)   | Yes    | 201                             | `#acceptsValidBoundaries[name length 255]`               |
| Surrounding whitespace        | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution`  |
| Length 256 (above max)        | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[name length 256]`           |
| Empty string                  | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[empty name]`                |
| Only spaces                   | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[blank name]`                |
| Missing or `null`             | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[missing/null name]`         |

### `address` (body, required, nonblank, 1–255 characters)

| Partition                   | Valid? | Expected                        | Test                                                    |
| --------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| Length 1 (lower boundary)   | Yes    | 201                             | `#acceptsValidBoundaries[address length 1]`             |
| Length 255 (upper boundary) | Yes    | 201                             | `#acceptsValidBoundaries[address length 255]`           |
| Surrounding whitespace      | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution` |
| Length 256 (above max)      | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[address length 256]`       |
| Empty string                | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[empty address]`            |
| Only spaces                 | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[blank address]`            |
| Missing or `null`           | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[missing/null address]`     |

### `latitude` and `longitude` (body, required, `-90..90` and `-180..180`)

| Partition                        | Valid? | Expected                        | Test                                                    |
| -------------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| `latitude` at `-90`, `0`, `90`   | Yes    | 201                             | `#acceptsValidBoundaries[latitude -90/0/90]`            |
| `longitude` at `-180`, `0`, `180`| Yes    | 201                             | `#acceptsValidBoundaries[longitude -180/0/180]`         |
| `latitude` `-90.0001` / `90.0001`| No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[latitude below -90/above]` |
| `longitude` `-180.0001` / `180.0001` | No | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[longitude below/above]`    |
| Missing or `null` coordinate     | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[missing/null lat/lng]`     |
| Non-numeric string coordinate    | No     | 400 `request.invalid_body`      | `#rejectsUnreadableBody[non-numeric coordinate]`        |

### `timezone` (body, required, 1–32 chars, Java `ZoneId`)

| Partition                    | Valid? | Expected                        | Test                                                    |
| ---------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| `America/New_York` (trimmed) | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution` |
| `UTC`                        | Yes    | 201                             | `#acceptsValidBoundaries[timezone UTC]`                 |
| Unrecognized region ID       | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidVenueRequest[unrecognized timezone]`    |
| Wrong casing                 | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidVenueRequest[lowercase timezone]`       |
| Fixed offset (`+02:00`)      | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidVenueRequest[fixed-offset timezone]`    |
| Empty, blank, missing, `null`| No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[missing/null/empty/blank]` |
| Length 33 (above max)        | No     | 400 `request.validation_failed` | `#rejectsInvalidVenueRequest[timezone length 33]`       |

### Request body, attribution, and authorization

| Partition                              | Valid? | Expected                   | Test                                                    |
| -------------------------------------- | ------ | -------------------------- | ------------------------------------------------------- |
| Empty or malformed JSON body           | No     | 400 `request.invalid_body` | `#rejectsUnreadableBody[empty body/malformed JSON]`     |
| Same payload from two clients          | Yes    | Two distinct venue IDs     | `#repeatedPayloadsCreateDistinctVenuesAttributedPerClient` |
| Missing, malformed, or unknown API key | No     | 401                        | `ApiAuthorizationTest` (route listed in `Routes`)       |

## Unit tests

Tests in `VenueSubmissionServiceTest.AddVenue` mock repositories and cover
`VenueService.addVenue(client, request)` after DTO validation:

| Partition                        | Expected                                     | Test                                                   |
| -------------------------------- | -------------------------------------------- | ------------------------------------------------------ |
| Valid `America/New_York` / `UTC` | Trims text, attributes client, calls save    | `#createsNormalizedVenueAttributedToAuthenticatedClient` |
| Invalid or fixed-offset timezone | Throws `venue.invalid_timezone`, saves nothing | `#rejectsUnknownTimezone`                            |
| Repeated identical submissions   | Persists separate `Venue` entities           | `#repeatedSubmissionsCreateDistinctVenues`             |
