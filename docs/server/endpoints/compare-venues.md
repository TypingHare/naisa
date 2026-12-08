# Compare venues

`GET /v1/venues/comparison`

Compares two to five venues for a sport by distance, price, and crowd level.

Requires `Authorization: Bearer <apiKey>`. Responses use the
[Capsule format](../architecture.md#capsule).

## Request

All query parameters are required:

| Parameter   | Rules                                          |
| ----------- | ---------------------------------------------- |
| `venueIds`  | 2–5 distinct positive IDs, separated by commas |
| `sportId`   | Positive sport ID; every venue must offer it   |
| `latitude`  | User latitude, -90 to 90                       |
| `longitude` | User longitude, -180 to 180                    |

```http
GET /v1/venues/comparison?venueIds=1,2&sportId=1&latitude=40.81&longitude=-73.96
```

## Response

HTTP 200:

```json
{
    "message": "Venues compared.",
    "data": {
        "venueComparisonResponses": [
            {
                "venueId": 1,
                "name": "Venue A",
                "distanceKm": 0.52,
                "hourlyPrice": 20.0,
                "isIndoor": true,
                "openNow": true,
                "crowdLevelScore": 1.0,
                "crowdLevel": "LIGHT"
            },
            {
                "venueId": 2,
                "name": "Venue B",
                "distanceKm": 1.24,
                "hourlyPrice": 10.0,
                "isIndoor": false,
                "openNow": false,
                "crowdLevelScore": null,
                "crowdLevel": null
            }
        ],
        "nearestVenueIds": [1, 2],
        "cheapestVenueIds": [2, 1],
        "leastCrowdedVenueIds": [1]
    }
}
```

`venueComparisonResponses` lists the venues in the order they were requested.
For each venue:

| Field             | Meaning                                                                                               |
| ----------------- | ----------------------------------------------------------------------------------------------------- |
| `distanceKm`      | Distance from the user's location in kilometers                                                       |
| `hourlyPrice`     | Hourly price of the requested sport at this venue                                                     |
| `isIndoor`        | Whether the requested sport is played indoors at this venue                                           |
| `openNow`         | Whether the venue is open at the current time in `America/New_York`; false if it has no opening hours |
| `crowdLevelScore` | Weighted crowd score from 0 (`EMPTY`) to 4 (`PACKED`), or null without recent reports                 |
| `crowdLevel`      | `crowdLevelScore` rounded to the nearest level (2.5 becomes `BUSY`), or null without recent reports   |

Crowd values come from the [crowd-status calculation](get-crowd-status.md) for
the requested sport, so both venue-wide reports and reports for that sport
count.

The three ID lists rank the venues separately, each from lowest to highest:

| Field                  | Ranked by                                                                                                      |
| ---------------------- | -------------------------------------------------------------------------------------------------------------- |
| `nearestVenueIds`      | `distanceKm`                                                                                                   |
| `cheapestVenueIds`     | `hourlyPrice`                                                                                                  |
| `leastCrowdedVenueIds` | `crowdLevelScore`; venues without a crowd level are left out, so the list is empty if none have recent reports |

Ties are broken by the lower venue ID. No overall score is calculated.

## Call-order constraints

1. Include `Authorization: Bearer <apiKey>`. Get a key from
   [`POST /v1/clients`](issue-key.md) if issuance is enabled, or use a key from
   the database operator.
2. `sportId` and all 2–5 `venueIds` must already exist, and every requested
   venue must offer that sport in `venue_sports` (typically discovered via
   [`GET /v1/venues`](search-venues.md) or
   [`GET /v1/venues/{venueId}`](get-venue.md)).
3. Crowd rankings immediately reflect eligible reports submitted via
   [`POST /v1/venues/{venueId}/crowd-reports`](report-crowd.md) within the
   past 120 minutes.

## Errors

| Status | `errorCode`                 | Cause                                                   |
| ------ | --------------------------- | ------------------------------------------------------- |
| 400    | `request.validation_failed` | Missing or invalid query fields, or duplicate venue IDs |
| 404    | `sport.not_found`           | The sport does not exist                                |
| 404    | `venue.not_found`           | A venue does not exist                                  |
| 400    | `venue.sport_not_offered`   | A venue does not offer the sport                        |

Checks run in the order above. Venues are checked in the order they were
requested, and the first venue that fails decides the error.

All endpoints return HTTP 401 for a missing header
(`authorization.no_api_key_provided`), an invalid Bearer header
(`authorization.invalid_authorization_header`), or an unknown key
(`client.invalid_api_key`). Unexpected failures return HTTP 500 with
`server.internal_error`.
