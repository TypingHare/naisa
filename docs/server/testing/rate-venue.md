# Venue reviews: equivalence partitions

Partitions for
[`POST /v1/venues/{venueId}/reviews`](../endpoints/rate-venue.md),
`GET /v1/venues/{venueId}/reviews`, and the underlying `VenueService` methods.

Test names use `Class.Nested#method[case]`. API tests are in
`server/src/test/java/com/naisa/integration/`, and unit tests are in
`server/src/test/java/com/naisa/service/`.

## API tests: `POST /v1/venues/{venueId}/reviews`

Tests below are in `VenueReviewIntegrationTest.RateVenue` and
`ApiAuthorizationTest`.

### `venueId` (path)

| Partition                      | Valid? | Expected                        | Test                                 |
| ------------------------------ | ------ | ------------------------------- | ------------------------------------ |
| Existing venue                 | Yes    | 200                             | `#createsValidReview`                |
| Unknown positive ID (`999999`) | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[999999]` |
| `0` or `-1`                    | No     | 404 `venue.not_found`           | `#rejectsInvalidPathVenueId[0/-1]`   |
| Non-numeric (`abc`)            | No     | 400 `request.invalid_parameter` | `#rejectsInvalidPathVenueId[abc]`    |

### `externalUserID` (body, required, nonblank, 1–128 chars, exact match)

| Partition                     | Valid? | Expected                        | Test                                                 |
| ----------------------------- | ------ | ------------------------------- | ---------------------------------------------------- |
| Length 1 (lower boundary)     | Yes    | 200                             | `#createsValidReview[externalUserID length 1...]`    |
| Length 128 (upper boundary)   | Yes    | 200                             | `#createsValidReview[externalUserID length 128...]`  |
| Leading/trailing spaces       | Yes    | 200, preserved verbatim in DB   | `#createsValidReview[preserves externalUserID...]`   |
| Case and whitespace variants  | Yes    | Separate review rows created    | `#upsertsWithinScopeAndIsolatesByClientUserAndSport` |
| Length 129 (above max)        | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[externalUserID length 129]` |
| Missing key                   | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing externalUserID]` |
| Empty, blank, or `null`       | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null/empty/blank]`          |
| Wrong casing `externalUserId` | No     | 400 `request.validation_failed` | `#rejectsWrongUserIdFieldCasing`                       |

### `rating` (body, required integer 1–5)

| Partition                                | Valid? | Expected                        | Test                                                  |
| ---------------------------------------- | ------ | ------------------------------- | ----------------------------------------------------- |
| `1` (lower boundary) and `5` (upper)     | Yes    | 200                             | `#createsValidReview[...rating 1]` / `[...rating 5]`  |
| `0` (below min) and `6` (above max)      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[rating 0/6]`               |
| Missing key                              | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing rating]`        |
| `null`                                   | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null rating]`              |
| Decimal (`4.0`, `4.5`), overflow, string | No     | 400 `request.invalid_body`      | `#rejectsUnreadableBody[decimal/fractional/overflow]` |

### `comment` (body, required, nonblank, 1–2000 characters)

| Partition                   | Valid? | Expected                        | Test                                                |
| --------------------------- | ------ | ------------------------------- | --------------------------------------------------- |
| Length 1 and length 2000    | Yes    | 200                             | `#createsValidReview[comment length 1/2000]`        |
| Surrounding whitespace      | Yes    | 200, trimmed in DB              | `#createsValidReview[...trims comment]`             |
| Length 2001 (above max)     | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[comment length 2001]`    |
| Missing key                 | No     | 400 `request.validation_failed` | `#rejectsMissingRequiredField[missing comment]`     |
| Empty, blank, or `null`     | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[null/empty/blank]`       |

### `sportId` (body, optional positive integer) and scope

| Partition                        | Valid? | Expected                        | Test                                                 |
| -------------------------------- | ------ | ------------------------------- | ---------------------------------------------------- |
| Omitted or explicit `null`       | Yes    | 200, whole-venue review         | `#createsValidReview[omitted/explicit null sportId]` |
| Sport offered at venue           | Yes    | 200, sport-specific review      | `#createsValidReview[offered sportId]`               |
| Same client + user + venue/sport | Yes    | Updates row, keeps ID & created | `#upsertsWithinScopeAndIsolatesByClientUserAndSport` |
| Different client, same user      | Yes    | Separate review row created     | `#upsertsWithinScopeAndIsolatesByClientUserAndSport` |
| Sport not offered at venue       | No     | 400 `venue.sport_not_offered`   | `#rejectsSportNotOfferedByVenue`                     |
| `0` or `-1`                      | No     | 400 `request.validation_failed` | `#rejectsInvalidFieldValue[sportId 0/negative]`      |
| Empty/malformed JSON or bad key  | No     | 400 / 401                       | `#rejectsUnreadableBody`, `ApiAuthorizationTest`     |

## API tests: `GET /v1/venues/{venueId}/reviews`

Tests below are in `VenueReviewIntegrationTest.GetVenueReviews` and
`ApiAuthorizationTest`.

| Partition                          | Valid? | Expected                         | Test                                                         |
| ---------------------------------- | ------ | -------------------------------- | ------------------------------------------------------------ |
| Venue with mixed reviews/clients   | Yes    | 200, `updatedAt` desc, `id` desc | `#listsReviewsAcrossClientsOrderedByUpdatedAtDescThenIdDesc` |
| Venue with no reviews              | Yes    | 200, `data: []`                  | `#returnsEmptyListWhenVenueHasNoReviews`                     |
| Unknown, `0`, or `-1` venue ID     | No     | 404 `venue.not_found`            | `#rejectsInvalidPathVenueId[999999/0/-1]`                    |
| Non-numeric venue ID (`abc`)       | No     | 400 `request.invalid_parameter`  | `#rejectsInvalidPathVenueId[abc]`                            |
| Missing, malformed, or bad API key | No     | 401                              | `ApiAuthorizationTest` (route listed in `Routes`)            |

## Unit tests

Tests in `VenueSubmissionServiceTest.RateVenue` and
`VenueSubmissionServiceTest.GetVenueReviews`:

| Unit method       | Partition                         | Expected                                         | Test                                                             |
| ----------------- | --------------------------------- | ------------------------------------------------ | ---------------------------------------------------------------- |
| `rateVenue`       | New review (`null` vs `sportId`)  | Locks venue, inserts review, preserves user ID   | `#createsReviewForSelectedScope`                                 |
| `rateVenue`       | Existing review (`rating` 1 or 5) | Updates rating & comment, preserves ID/created   | `#updatesExistingReview`                                         |
| `rateVenue`       | Client & exact user scoping       | Queries exact `(clientId, userId, venue, sport)` | `#scopesLookupToAuthenticatedClientAndExternalUser`              |
| `rateVenue`       | Missing venue / unoffered sport   | Throws `venue.not_found` / `sport_not_offered`   | `#rejectsMissingVenue`, `#rejectsUnsupportedSport`               |
| `getVenueReviews` | Whole-venue + sport reviews       | Maps `id`, `rating`, `comment`, `sportId`        | `#mapsWholeVenueAndSportSpecificReviews`                         |
| `getVenueReviews` | Empty reviews / missing venue     | Returns `[]` / throws `venue.not_found`          | `#returnsEmptyListWhenVenueHasNoReviews`, `#rejectsMissingVenue` |
