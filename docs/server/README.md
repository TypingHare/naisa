## Server

All documents in this directory discuss the `server` workspace, so all file
paths are relative to `server`. When developing the backend (server-side), we
open `server` as the project root directory in the IDE so that the IDE can find
`pom.xml` and recognize it as a Java project.

In [architecture.md](./architecture.md), we discuss the architecture of the
backend, which is a typical Spring Boot project. An application's architecture
refers to the major design decisions regarding dependencies (e.g., third-party
libraries and CLI tools), components (e.g., layers and utilities), communication
(e.g., protocols between endpoints), and so on.

## Endpoint documentation

- `GET /v1/health` returns `204 No Content` if the service responds. It takes no
  parameters or key and performs no database query.
- [Issue API key](./endpoints/issue-key.md)
- [Search venues](./endpoints/search-venues.md)
- [Search alternative venues](./endpoints/search-alternatives.md)
- [Get venue details](./endpoints/get-venue.md)
- [Compare venues](./endpoints/compare-venues.md)
- [Report crowd level](./endpoints/report-crowd.md)
- [Get crowd status](./endpoints/get-crowd-status.md)
- [Create a venue (Operation 8)](./endpoints/create-venue.md)
- [Venue reviews (Operation 9)](./endpoints/rate-venue.md)

## Testing documentation

- [Operations 1 to 4 and health](#operations-1-to-4-and-health)
- [Compare venues equivalence partitions](./testing/compare-venues.md)
- [Crowd report equivalence partitions](./testing/report-crowd.md)
- [Crowd status equivalence partitions](./testing/get-crowd-status.md)
- [Create venue equivalence partitions](./testing/create-venue.md)
- [Venue reviews equivalence partitions](./testing/rate-venue.md)
- [Database constraints and seeders](./testing/database-and-seeders.md)
- [Class and integration tests](#class-and-integration-tests)

### Operations 1 to 4 and health

Unit tests use Mockito repositories with fixed data and, for search, a fixed
time. The method names below identify the tests for each partition.

| Unit and input                                  | Partition and expected result                                                                                                                                                                                                                                   | Test                                                                                                                                                                                                                                                                      |
| ----------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Venue search, sport                             | Known sport returns results or an empty list. Unknown sport stops before loading offerings and hours.                                                                                                                                                           | `VenueSearchTest#returnsMatchingVenue`, `#rejectsUnknownSport`                                                                                                                                                                                                            |
| Venue search, radius and coordinates            | A venue at the origin matches a zero radius. A farther venue needs a larger radius. Every member must be in range. Distances follow member order.                                                                                                               | `VenueSearchTest#appliesInclusiveRadius`, `#returnsEmptyWhenAllVenuesAreTooFarAway`, `GroupVenueSearchTest#returnsIndividualDistancesForOneMember`, `#excludesVenueNearOnlyOneMember`, `#preservesMemberOrderWhenLocationsAreReversed`, `#supportsTenMembersAtZeroRadius` |
| Venue search, budget                            | Zero and positive budgets go to the inclusive price query. No affordable offering gives an empty list.                                                                                                                                                          | `VenueSearchTest#returnsEmptyWhenNoAffordableOfferingsExist`                                                                                                                                                                                                              |
| Venue search, date and time                     | A request one second before the current time fails. The current time and one second later succeed. At opening and before closing match. Before opening, at closing, and missing hours give no match. Overnight and 24-hour intervals also use these boundaries. | `VenueSearchTest#rejectsPastTime`, `#acceptsCurrentOrFutureTime`, `#appliesOpeningHours`, `#matchesAnyIntervalAndExcludesMissingHours`                                                                                                                                    |
| Alternatives, allowed changes and search limits | With an open match, keep the original values. Change only permitted values, within the date, time, price, and distance limits. Exclude closed venues and reject offerings outside the extended radius.                                                          | `GroupVenueSearchTest.Alternatives#keepsOriginalConstraintsAndExcludesVenuesWithoutHours`, `#suggestsOnlyTheIncreasesRequiredForAnOpenVenue`, `#rejectsOfferingsOutsideTheExtendedRadius`                                                                                 |
| Alternatives, date and time                     | Keep time-only suggestions on the requested day. Include the current time and exclude earlier suggestions. Return at most ten results in rank order.                                                                                                            | `GroupVenueSearchTest.Alternatives#keepsTimeOnlySuggestionsOnTheRequestedDay`, `#includesTheCurrentTimeAndOmitsEarlierSuggestions`, `#ranksAndLimitsAlternatives`                                                                                                         |
| Venue retrieval, venue ID                       | Return sports and hours when present and empty lists when absent. A missing venue fails before related queries.                                                                                                                                                 | `VenueServiceTest.GetVenueInfo#mapsPresentOrMissingSportsAndHours`, `#rejectsUnknownVenue`                                                                                                                                                                                |

For test database startup, `TestDatabaseConfigurationTest` maps loopback hosts
and default or explicit ports to
`recreatesTheConfiguredDatabaseBeforeMigrating`. Null and malformed URLs, a
missing database name, and a remote host map to
`rejectsInvalidTestDatabaseUrlBeforeConnecting`. See the
[database partitions](./testing/database-and-seeders.md#test-database-configuration-unit-tests-testdatabaseconfigurationtest)
for the profile, seeder, and JDBC failure cases.

The API tests use MockMvc and PostgreSQL. Spring validates query fields before
the service runs. The search routes share the same query fields, plus
`allowedChanges` for alternatives.

| Route and input                                             | Partition and expected result                                                                                                                                                                                                                                  | Test                                                                                                                                                                                               |
| ----------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `POST /v1/clients`, no request fields                       | Issuance enabled gives HTTP 201 with a UUID. Two requests give distinct keys. The new key can authorize a venue lookup. The disabled setting leaves the controller unregistered.                                                                               | `ClientIntegrationTest#issuedApiKeyIsAUuid`, `#separateClientsReceiveDistinctApiKeys`, `#issuedApiKeyAuthorizesProtectedRequest`, `#disabledKeyIssuanceDoesNotRegisterController`                  |
| `GET /v1/health`, no request fields                         | No authorization header required. HTTP 204.                                                                                                                                                                                                                    | `ClientIntegrationTest#healthReturnsNoContentWithoutAuthorization`                                                                                                                                 |
| Both search routes, coordinates and group size              | Latitude and longitude at their limits and just inside bind successfully on search. A missing field, text, or values outside the limits give HTTP 400 on both routes. Group sizes 1, 2, 9, and 10 work on search. Sizes 0 and 11 give HTTP 400 on both routes. | `VenueIntegrationTest#searchAcceptsCoordinateLimits`, `#searchAcceptsSupportedGroupSizes`, `#bothSearchRoutesValidateSharedFields`, `#bothSearchRoutesRejectUnsupportedGroupSizes`                 |
| Both search routes, `sportId`, `date`, and `time`           | Valid sport and a future date and time reach the service. Missing or malformed fields and a sport ID at or below zero give HTTP 400. An unknown positive sport gives HTTP 404. A past date gives HTTP 400.                                                     | `VenueIntegrationTest#searchAcceptsSupportedGroupSizes`, `#alternativesFindsVenueWithOnlyATimeChange`, `#bothSearchRoutesValidateSharedFields`, `#bothSearchRoutesRejectUnknownSportsAndPastDates` |
| Both search routes, `maxDistance` and `budget`              | Zero radius includes a venue at the origin. A small positive radius also works. A negative or malformed radius or budget and a missing radius give HTTP 400. Missing budget defaults to zero. At and above the venue price matches. Just below does not match. | `VenueIntegrationTest#searchAcceptsSupportedGroupSizes`, `#searchAppliesOpeningHoursAndBudget`, `#searchAcceptsCoordinateLimits`, `#bothSearchRoutesValidateSharedFields`                          |
| `GET /v1/venues`, results                                   | Opening time is inclusive and closing time is exclusive. A search outside the hours or with no nearby venue gives HTTP 200 with an empty list.                                                                                                                 | `VenueIntegrationTest#searchAppliesOpeningHoursAndBudget`, `#searchReturnsEmptyListWhenNoVenuesAreNearby`                                                                                          |
| `GET /v1/venues/alternatives`, `allowedChanges` and results | One permission and a comma-separated set both work. Missing, empty, lowercase, or an unrecognized token gives HTTP 400. No nearby offering gives HTTP 404. A nearby offering with no permitted opening time gives HTTP 200 and an empty list.                  | `VenueIntegrationTest#alternativesFindsVenueWithOnlyATimeChange`, `#alternativesRejectsInvalidAllowedChanges`, `#alternativesDistinguishesNoOfferingsFromClosedVenues`                             |
| `GET /v1/venues/{venueId}`, ID                              | A stored ID gives HTTP 200, with empty lists when the venue has no sports or hours. Zero, negative, and unknown numeric IDs give HTTP 404. Text or a value above the `long` range gives HTTP 400.                                                              | `VenueIntegrationTest#venueDetailsIncludesAvailableSportsAndHours`, `#venueDetailsRejectsUnknownOrMalformedIds`                                                                                    |

`ApiAuthorizationTest#certainEndpointsShouldRequireAuthorization` checks all
protected routes with a missing header, a short key, a valid-length unknown key,
and a valid key. The first three give HTTP 401. A valid key reaches the route's
own validation or business logic.

### Class and integration tests

The class tests exercise cooperating methods through service entry points. The
integration tests repeat the scenarios below through controllers, real Spring
services, JPA repositories, and PostgreSQL. Each integration test uses the
Spring `test` profile. The profile recreates the test database, applies the
Flyway migrations, and runs the seeders. `VenueIntegrationTest` rolls back its
test fixtures after each case.

| Scenario                                                                 | Unit or class test with doubles                                                                                                                     | Test with real dependencies                                                                                                                                                                             |
| ------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Search applies radius, budget, and opening hours                         | `VenueSearchTest#appliesInclusiveRadius`, `#appliesOpeningHours`, `#returnsEmptyWhenNoAffordableOfferingsExist`                                     | `VenueIntegrationTest#searchAcceptsSupportedGroupSizes`, `#searchAppliesOpeningHoursAndBudget`, `DatabaseRepositoryTest#filtersOfferingsBySportAndInclusiveBudget`                                      |
| Alternatives change only allowed search inputs                           | `GroupVenueSearchTest.Alternatives#suggestsOnlyTheIncreasesRequiredForAnOpenVenue`                                                                  | `VenueIntegrationTest#alternativesFindsVenueWithOnlyATimeChange`                                                                                                                                        |
| Venue lookup maps related records and rejects unknown IDs                | `VenueServiceTest.GetVenueInfo#mapsPresentOrMissingSportsAndHours`, `#rejectsUnknownVenue`                                                          | `VenueIntegrationTest#venueDetailsIncludesAvailableSportsAndHours`, `#venueDetailsRejectsUnknownOrMalformedIds`                                                                                         |
| Comparison rejects duplicate IDs, unknown venues, and unsupported sports | `VenueComparisonServiceTest.Errors#rejectsDuplicateIds`, `#rejectsUnknownVenue`, `#rejectsSportNotOffered`                                          | `VenueComparisonIntegrationTest` repeats these cases through HTTP.                                                                                                                                      |
| Crowd status handles missing reports and the newest report per reporter  | `CrowdReportServiceTest` uses repository doubles to check aggregation and the empty result.                                                         | `CrowdIntegrationTest` checks empty status, latest reports, and separate clients. `DatabaseRepositoryTest#returnsEachReportersLatestEligibleReportInOrder` checks the PostgreSQL query and time cutoff. |
| Venue and review writes preserve client and review scope                 | `VenueSubmissionServiceTest` checks normalization, client attribution, and insert or update within the review scope.                                | `VenueSubmissionIntegrationTest#createsVenueWithNormalizedFieldsAndClientAttribution`, `#upsertsWithinScopeAndIsolatesByClientUserAndSport`                                                             |
| Startup recreates, migrates, and seeds the test database                 | `TestDatabaseConfigurationTest` checks JDBC and Flyway call order with doubles. `DatabaseSeederTest` checks repeatability with mocked repositories. | All tests extending `IntegrationTest` start with real PostgreSQL and Flyway. `VenueIntegrationTest#startupSeedsMultipleRelatedRecordsAtAVenue` checks the stored results.                               |

`ClientIntegrationTest#issuedApiKeyAuthorizesProtectedRequest` also links real
key generation, persistence, authorization, and venue retrieval in one scenario.
The service uses PostgreSQL as its external data store. The catalog import is a
deployment step. The server does not call the catalog source websites at
runtime. CI runs the unit and integration groups with `make run-unit-tests` and
`make run-integration-tests`.
