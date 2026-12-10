# Create venue: equivalence partitions

Partitions for [`POST /v1/venues`](../endpoints/create-venue.md) and
`VenueService.addVenue`, mapped to the tests that verify each case.

Test names use `Class#method[case]` or `Class.Nested#method[case]`. API tests
are in `server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests

Tests below are in `CreateVenueIntegrationTest` (rolled back per test) and
`ApiAuthorizationTest`.

### `name` (body, required, nonblank, 1–255 characters)

| Partition                   | Valid? | Expected                        | Test                                                    |
| --------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| Length 1 (lower boundary)   | Yes    | 201                             | `#acceptsValidBoundary[name length 1]`                  |
| Length 255 (upper boundary) | Yes    | 201                             | `#acceptsValidBoundary[name length 255]`                |
| Surrounding whitespace      | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution` |
| Length 256 (above max)      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[name length 256]`            |
| Empty string                | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[empty name]`                 |
| Only spaces                 | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[blank name]`                 |
| Missing key                 | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing name]`            |
| `null`                      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null name]`                  |

### `address` (body, required, nonblank, 1–255 characters)

| Partition                   | Valid? | Expected                        | Test                                                    |
| --------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| Length 1 (lower boundary)   | Yes    | 201                             | `#acceptsValidBoundary[address length 1]`               |
| Length 255 (upper boundary) | Yes    | 201                             | `#acceptsValidBoundary[address length 255]`             |
| Surrounding whitespace      | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution` |
| Length 256 (above max)      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[address length 256]`         |
| Empty string                | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[empty address]`              |
| Only spaces                 | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[blank address]`              |
| Missing key                 | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing address]`         |
| `null`                      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null address]`               |

### `latitude` and `longitude` (body, required, `-90..90` and `-180..180`)

| Partition                            | Valid? | Expected                        | Test                                                     |
| ------------------------------------ | ------ | ------------------------------- | -------------------------------------------------------- |
| `latitude` at `-90`, `0`, `90`       | Yes    | 201                             | `#acceptsValidBoundary[latitude -90/0/90]`               |
| `longitude` at `-180`, `0`, `180`    | Yes    | 201                             | `#acceptsValidBoundary[longitude -180/0/180]`            |
| `latitude` `-90.0001` / `90.0001`    | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[latitude below -90/above 90]` |
| `longitude` `-180.0001` / `180.0001` | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[longitude below/above 180]`   |
| Missing `latitude` / `longitude`     | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing latitude/long]`    |
| `null` `latitude` / `longitude`      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null latitude/longitude]`     |
| Non-numeric string coordinate        | No     | 400 `request.invalid_body`      | `#rejectsUnreadableBody[non-numeric coordinate]`         |

### `timezone` (body, required, 1–32 chars, Java `ZoneId`)

| Partition                    | Valid? | Expected                        | Test                                                    |
| ---------------------------- | ------ | ------------------------------- | ------------------------------------------------------- |
| `America/New_York` (trimmed) | Yes    | 201, trimmed in DB              | `#createsVenueWithNormalizedFieldsAndClientAttribution` |
| `UTC`                        | Yes    | 201                             | `#acceptsValidBoundary[timezone UTC]`                   |
| Unrecognized region ID       | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidFieldValue[unrecognized timezone]`      |
| Wrong casing                 | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidFieldValue[lowercase timezone]`         |
| Fixed offset (`+02:00`)      | No     | 400 `venue.invalid_timezone`    | `#rejectsInvalidFieldValue[fixed-offset timezone]`      |
| Missing key                  | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing timezone]`        |
| Empty, blank, or `null`      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null/empty/blank timezone]`  |
| Length 33 (above max)        | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[timezone length 33]`         |

### Request body, attribution, and authorization

| Partition                              | Valid? | Expected                   | Test                                                       |
| -------------------------------------- | ------ | -------------------------- | ---------------------------------------------------------- |
| Empty or malformed JSON body           | No     | 400 `request.invalid_body` | `#rejectsUnreadableBody[empty body/malformed JSON]`        |
| Same payload from two clients          | Yes    | Two distinct venue IDs     | `#repeatedPayloadsCreateDistinctVenuesAttributedPerClient` |
| Missing, malformed, or unknown API key | No     | 401                        | `ApiAuthorizationTest` (route listed in `Routes`)          |

### Optional sport offering (`sportId`, `hourlyPrice`, `isIndoor`, `hasLighting`)

Tests below are in `CreateVenueSportIntegrationTest` (rolled back per test).

| Partition                                          | Valid? | Expected                                                      | Test                                                                  |
| -------------------------------------------------- | ------ | ------------------------------------------------------------- | --------------------------------------------------------------------- |
| No sport fields (existing behavior)                | Yes    | 201, no sport offering                                        | Venue tests above; `VenueSubmissionServiceTest#createsNormalized...`  |
| Existing `sportId` with price and `isIndoor`       | Yes    | 201, offering saved and shown under `sports` of `GET /venues` | `#createsVenueWithSportOffering`                                      |
| `hourlyPrice` `0` (at lower boundary)              | Yes    | 201                                                           | `#createsVenueWithSportOffering[price 0 ...]`                         |
| `hourlyPrice` with two decimals, ten integer digits | Yes   | 201                                                           | `#createsVenueWithSportOffering[price with two decimals / 10 digits]` |
| `hasLighting` omitted, `true`, or `false`          | Yes    | 201, stored as unknown, lit, or unlit                         | `#createsVenueWithSportOffering` (all three cases)                    |
| `sportId` without `hourlyPrice` or without `isIndoor`, or alone | No | 400 `request.validation_failed`                      | `#rejectsInvalidSportFields[sportId without ...]`                     |
| `hourlyPrice`, `isIndoor`, or `hasLighting` without `sportId` | No | 400 `request.validation_failed`                        | `#rejectsInvalidSportFields[... without sportId]`                     |
| `sportId` `0` or `-1` (at or below minimum)        | No     | 400 `request.validation_failed`                               | `#rejectsInvalidSportFields[sportId 0 / negative sportId]`            |
| `hourlyPrice` `-0.01` (below minimum)              | No     | 400 `request.validation_failed`                               | `#rejectsInvalidSportFields[negative hourlyPrice]`                    |
| `hourlyPrice` with three decimals                  | No     | 400 `request.validation_failed`                               | `#rejectsInvalidSportFields[hourlyPrice with three decimals]`         |
| Non-numeric `hourlyPrice`, non-boolean `isIndoor`  | No     | 400 `request.invalid_body`                                    | `#rejectsInvalidSportFields[non-numeric ... / non-boolean ...]`       |
| Positive `sportId` that does not exist             | No     | 404 `sport.not_found`, no venue created                       | `#rejectsUnknownSportWithoutCreatingAVenue`                           |

## Unit tests

Tests in `VenueSubmissionServiceTest.AddVenue` mock repositories and cover
`VenueService.addVenue(client, request)` after DTO validation:

| Partition                                                                    | Expected                                                                             | Test                                                     |
| ---------------------------------------------------------------------------- | ------------------------------------------------------------------------------------ | -------------------------------------------------------- |
| Valid `America/New_York` / `UTC`                                             | Trims text, attributes client, calls save                                            | `#createsNormalizedVenueAttributedToAuthenticatedClient` |
| Invalid or fixed-offset timezone                                             | Throws `venue.invalid_timezone`, saves nothing                                       | `#rejectsUnknownTimezone`                                |
| Repeated identical submissions                                               | Persists separate `Venue` entities                                                   | `#repeatedSubmissionsCreateDistinctVenues`               |
| Sport, price, and `isIndoor` given; `hasLighting` `true`, `false`, or `null` | Saves the venue, then one `VenueSport` with the same venue, sport, price, and flags  | `#createsSportOfferingWithVenue`                         |
| Sport without price or `isIndoor`, or sport details without a sport          | Throws `request.validation_failed`, saves nothing                                    | `#rejectsIncompleteSportOffering` (six combinations)     |
| Unknown `sportId`                                                            | Throws `sport.not_found`; the venue is not saved                                     | `#rejectsUnknownSportWithoutSavingTheVenue`              |
