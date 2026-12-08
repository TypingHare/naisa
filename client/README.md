# Venue Finder — a NAISA client

Venue Finder is a command-line client for the NAISA venue service. It helps a
group of players pick a sports venue that works for everyone. Its main command,
`plan`, combines several API calls with its own ranking logic: it searches for
venues every member can reach, looks up how crowded each one is, filters them,
and ranks them by distance, price, and crowd.

<!-- Authors: Emily Wang, Claude Code -->

## Commands

| Command              | What the user gets                                              | Endpoints                                                                    |
| -------------------- | --------------------------------------------------------------- | ---------------------------------------------------------------------------- |
| `plan`               | The best venues for a group, ranked by the client               | `GET /v1/venues`, then `GET /v1/venues/{id}/crowd-status` for each candidate |
| `search`             | Venues within reach of every group member                       | `GET /v1/venues`                                                             |
| `show`               | Address, sports, prices, and opening hours                      | `GET /v1/venues/{id}`                                                        |
| `compare`            | Side-by-side view with the nearest, cheapest, and least crowded | `GET /v1/venues/comparison`                                                  |
| `crowd`              | The current crowd level                                         | `GET /v1/venues/{id}/crowd-status`                                           |
| `report`             | Shares how crowded a venue is right now                         | `POST /v1/venues/{id}/crowd-reports`                                         |
| `review`             | Rates a venue from 1 to 5                                       | `POST /v1/venues/{id}/reviews`                                               |
| `add-venue`          | Submits a venue that is missing                                 | `POST /v1/venues`                                                            |
| `register`, `whoami` | Gets and shows this instance's API key                          | `POST /v1/clients`                                                           |
| `health`             | Checks that the service is reachable                            | `GET /v1/health`                                                             |

### What `plan` does on top of the API

1. Searches for venues that every member can reach (`--at` once per member).
2. Keeps the 15 nearest results and asks the service for the crowd at each one.
3. Applies the user's filters: `--indoor`, `--lit` (drops venues known to have
   no lights), and `--max-crowd LEVEL`.
4. Scores each venue. Distance (for the farthest member), price, and crowd (0–4)
   are each scaled to 0–1 and weighted by `--prefer`: `balanced` (0.4/0.3/0.3),
   `close`, `cheap`, or `quiet` (0.7 on that factor). A venue with no recent
   reports counts as MODERATE.
5. Prints the best `--top` venues (default 3). Lower scores are better.

The ranking code is in [`naisa_client/planner.py`](naisa_client/planner.py) and
has its own unit tests.

## Independence from the service

The client is written in Python and talks to the service only over HTTP, using
the endpoints documented in [`docs/server/endpoints`](../docs/server/endpoints).
It shares no code with the Java service and never connects to its database. Any
other service that implements the same endpoints and response format
(`{"message", "data", "errorCode"}`) works with it: point `--base-url` at it.

## Build and run

Requires Python 3.10 or newer.

```sh
cd client
python3 -m venv .venv
source .venv/bin/activate          # Windows: .venv\Scripts\activate
pip install -r requirements.txt
python -m naisa_client --help
```

## Connect to the cloud service

By default the client uses our Cloud Run deployment:

```
https://naisa-api-573131169487.us-east4.run.app
```

To use another service (for example a local one), set `NAISA_BASE_URL` or pass
`--base-url`:

```sh
export NAISA_BASE_URL=http://localhost:8080
python -m naisa_client health
```

### API keys on the cloud service

Our cloud deployment turns off `POST /v1/clients`, so random visitors cannot
create API keys. There, `register` fails, and every command except `health`
needs a key that the team gives you. Save it as a profile, one file per
instance:

```sh
mkdir -p ~/.naisa-client
cat > ~/.naisa-client/default.json <<'JSON'
{
  "base_url": "https://naisa-api-573131169487.us-east4.run.app",
  "client_id": <client ID>,
  "api_key": "<API key>"
}
JSON
chmod 600 ~/.naisa-client/default.json
```

`base_url` must match the URL the client uses exactly, with no trailing `/`. For
a second instance, save another key as `~/.naisa-client/<name>.json` and pass
`--profile <name>`. `whoami` shows which client ID a profile uses. On a local
service with key issuing turned on, `register` does this for you.

## Example session

These commands use venues and sports in the cloud database. Basketball is sport
3, and venues 2, 7, and 18 are Bronx parks that offer it.

```sh
# Two players in the Bronx want basketball (sport 3) at 18:00 on Dec. 10.
python -m naisa_client plan --sport 3 --date 2026-12-10 --time 18:00 \
    --at 40.8400,-73.9000 --at 40.8300,-73.9200 --max-km 3

# Same, but as quiet as possible and no busier than MODERATE.
python -m naisa_client plan --sport 3 --date 2026-12-10 --time 18:00 \
    --at 40.8400,-73.9000 --at 40.8300,-73.9200 --max-km 3 \
    --prefer quiet --max-crowd moderate

python -m naisa_client show 7
python -m naisa_client compare 2 7 18 --sport 3 --at 40.8400,-73.9000
python -m naisa_client crowd 7 --sport 3
python -m naisa_client --user alice report 7 busy --sport 3
python -m naisa_client --user alice review 7 5 "Good courts." --sport 3
```

The service has no endpoint that lists sports, so sport IDs come from
`show <venueId>`. The service treats a missing budget as 0 (free venues only),
so the client always sends one; the default is `--budget 1000`.

## Multiple client instances

Each running copy of Venue Finder is a separate **client instance**:

1. On first use, an instance calls `POST /v1/clients` and receives its own API
   key (on our cloud deployment, the team gives out keys instead; see
   [API keys on the cloud service](#api-keys-on-the-cloud-service)). The key is
   saved locally in `~/.naisa-client/<profile>.json` (readable only by the
   current user).
2. Every later request sends `Authorization: Bearer <apiKey>`. The service maps
   the key to a client ID, so it knows which instance sent each request and
   which crowd reports, reviews, and venues came from which instance.
3. Inside one instance, different people are told apart by `--user`, which is
   sent as `externalUserId`. The service identifies a reporter or reviewer by
   **client ID + externalUserId**, so "alice" on laptop A and "alice" on laptop
   B are different reporters.

Two laptops running the client at the same time therefore have two different
keys and never overwrite each other's data. To simulate two instances on one
machine, use different profiles: `--profile laptop-a` and `--profile laptop-b`.
`whoami` shows which client ID an instance has.

API keys are never committed to the repository.

## Tests

```sh
python -m pytest tests -v
```

- [`tests/test_planner.py`](tests/test_planner.py): unit tests for the ranking
  logic. They always run and need no service.
- [`tests/test_e2e.py`](tests/test_e2e.py): end-to-end tests against a live
  service. They run only when `NAISA_BASE_URL` is set. They register two
  instances, create a fresh venue, and check crowd reports, reviews,
  per-instance separation, and invalid inputs. To also test search and compare
  against existing venues, set `NAISA_E2E_SPORT_ID`, `NAISA_E2E_LAT`, and
  `NAISA_E2E_LON` (for example `3`, `40.84`, and `-73.90`). Each run creates one
  new venue. Because they register new instances, they need a service with
  `POST /v1/clients` turned on.

The manual checklist, including `plan` and the two-machine test, is in
[`E2E_CHECKLIST.md`](E2E_CHECKLIST.md).
