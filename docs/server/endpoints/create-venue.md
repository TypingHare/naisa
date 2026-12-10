# Create a venue

`POST /v1/venues`

Creates a venue and records the authenticated client as its submitter. The request
can also add one sport offered at the venue, so the venue is searchable for that
sport once its opening hours exist.

Requires `Authorization: Bearer <apiKey>`. Responses use the
[Capsule format](../architecture.md#capsule).

## Request

Send `Content-Type: application/json`. The first five fields are required. The
sport fields are optional as a group.

| Body field    | Rules                                                                                                          |
| ------------- | -------------------------------------------------------------------------------------------------------------- |
| `name`        | Nonblank string; at most 255 characters                                                                        |
| `address`     | Nonblank string; at most 255 characters                                                                        |
| `latitude`    | Number from -90 to 90                                                                                          |
| `longitude`   | Number from -180 to 180                                                                                        |
| `timezone`    | Nonblank string; at most 32 characters; recognized Java time zone                                              |
| `sportId`     | Optional positive integer; ID of an existing sport. When present, `hourlyPrice` and `isIndoor` are required    |
| `hourlyPrice` | Number from 0 with at most two decimal places and ten integer digits; only valid with `sportId`                |
| `isIndoor`    | Boolean; only valid with `sportId`                                                                             |
| `hasLighting` | Optional boolean; `null` or omitted means unknown; only valid with `sportId`                                   |

```json
{
    "name": "Riverside Court",
    "address": "1 Riverside Drive, New York, NY",
    "latitude": 40.812345,
    "longitude": -73.961234,
    "timezone": "America/New_York"
}
```

To create the venue with a sport, add the sport fields:

```json
{
    "name": "Riverside Court",
    "address": "1 Riverside Drive, New York, NY",
    "latitude": 40.812345,
    "longitude": -73.961234,
    "timezone": "America/New_York",
    "sportId": 3,
    "hourlyPrice": 12.50,
    "isIndoor": true,
    "hasLighting": true
}
```

Name, address, and time zone are trimmed after field validation. Time zones are
case-sensitive; `America/New_York` and `UTC` are accepted, while `+02:00` is
rejected. Coordinates are supplied by the caller; the address is not converted
into coordinates. A sport offering needs a price and an indoor flag because
every offering stores both, so `sportId` alone is rejected, as are the other
sport fields without `sportId`.

## Response

HTTP 201:

```json
{ "message": "Venue created.", "data": { "id": 123 } }
```

Every successful request creates a new venue, even if the name or address
already exists. With `sportId`, the venue and its sport offering are saved
together, and a failure saves neither. The offering appears under `sports` in
[`GET /v1/venues/{venueId}`](get-venue.md). Opening hours are not created here.
The venue can be retrieved and reviewed immediately, but searches also need
opening hours to be added separately.

## Call-order constraints

1. Include `Authorization: Bearer <apiKey>` in this request. Get a key from
   [`POST /v1/clients`](issue-key.md) if issuance is enabled, or use a key from
   the database operator.
2. A `sportId` must already exist in the database. The service has no endpoint
   that lists sports; use the IDs shown under `sports` by
   [`GET /v1/venues/{venueId}`](get-venue.md).
3. Once this endpoint returns `data.id`, you can immediately query
   [`GET /v1/venues/{venueId}`](get-venue.md) or submit and list reviews via
   [`POST /v1/venues/{venueId}/reviews`](rate-venue.md) and
   `GET /v1/venues/{venueId}/reviews`. A review that names a `sportId` needs the venue to offer that sport, which
   this request can set up.
4. Search ([`GET /v1/venues`](search-venues.md)), alternatives
   ([`GET /v1/venues/alternatives`](search-alternatives.md)), and comparison
   ([`GET /v1/venues/comparison`](compare-venues.md)) only match venues after
   their sports and opening intervals exist in the database.

## Errors

| Status | `errorCode`                 | Cause                                                                                                                                                                            |
| ------ | --------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 400    | `request.invalid_body`      | Missing or unreadable JSON body, including a non-numeric `hourlyPrice` or non-boolean `isIndoor`                                                                                 |
| 400    | `request.validation_failed` | Missing or invalid body fields, including `sportId` without `hourlyPrice` and `isIndoor`, sport fields without `sportId`, a non-positive `sportId`, or invalid `hourlyPrice`     |
| 400    | `venue.invalid_timezone`    | Time zone is not recognized                                                                                                                                                      |
| 404    | `sport.not_found`           | `sportId` does not exist; no venue is created                                                                                                                                    |

All endpoints return HTTP 401 for a missing header
(`authorization.no_api_key_provided`), an invalid Bearer header
(`authorization.invalid_authorization_header`), or an unknown key
(`client.invalid_api_key`). Unexpected failures return HTTP 500 with
`server.internal_error`.
