# Venue Finder — a NAISA client

Venue Finder is a command-line and desktop GUI client for the NAISA venue
service. It helps a group of players organize recurring squads, track favorite
courts, pick a sports venue that works for everyone, schedule pickup games
with cost-split invites, and submit live crowd reports or reviews.

<!-- Authors: Emily Wang, Claude Code, Vincent Lai, Gemini -->

## Commands

After [setup](#build-and-run), run `python -m naisa_client` followed by one
command from the table and its arguments. Add `--help` after any command to see
what it takes. For Cloud Run,
[set up the `cloud` profile](#connect-to-the-cloud-service) before running
commands that need a key.

```sh
python -m naisa_client health
python -m naisa_client --profile cloud show 18
python -m naisa_client plan --help
```

| Command     | What the user gets                                              | Endpoints                                                                    |
| ----------- | --------------------------------------------------------------- | ---------------------------------------------------------------------------- |
| `plan`      | The best venues for a group, ranked by the client               | `GET /v1/venues`, then `GET /v1/venues/{id}/crowd-status` for each candidate |
| `search`    | Venues within reach of every group member                       | `GET /v1/venues`                                                             |
| `show`      | Address, sports, prices, and opening hours                      | `GET /v1/venues/{id}`                                                        |
| `compare`   | Side-by-side view with the nearest, cheapest, and least crowded | `GET /v1/venues/comparison`                                                  |
| `crowd`     | The current crowd level                                         | `GET /v1/venues/{id}/crowd-status`                                           |
| `report`    | Shares how crowded a venue is right now                         | `POST /v1/venues/{id}/crowd-reports`                                         |
| `review`    | Rates a venue from 1 to 5                                       | `POST /v1/venues/{id}/reviews`                                               |
| `add-venue` | Submits a missing venue (with an optional initial sport offering) | `POST /v1/venues`                                                            |
| `register`  | Saves an existing API key or requests a new one                 | `POST /v1/clients` for new keys                                              |
| `whoami`    | Shows the local profile and a masked API key                    | None                                                                         |
| `health`    | Checks that the service is reachable                            | `GET /v1/health`                                                             |
| `gui`       | Launches the Pickup Squad Organizer Tkinter desktop GUI         | Multiple (same REST endpoints)                                               |

### Client-owned features beyond a thin API frontend

On top of individual REST calls, Venue Finder manages its own local state and
multi-endpoint decision logic in [`naisa_client/store.py`](naisa_client/store.py)
and [`naisa_client/planner.py`](naisa_client/planner.py):

- **Saved Squads & Rosters:** Each profile stores recurring player rosters and
  lat/lon coordinates locally (`~/.naisa-client/workspace_<profile>.json`), so a
  group does not have to re-enter player coordinates for every outing.
- **Fairness, Crowd, Review, and Cost-Split Ranking:** `plan` combines
  `GET /v1/venues` with per-candidate `GET /v1/venues/{id}/crowd-status` and
  `GET /v1/venues/{id}/reviews`, applies client-side filters (`--indoor`,
  `--lit`, `--max-crowd`), penalizes lopsided member travel spread
  (`max - min`), factors in star ratings, and calculates per-player cost split
  for custom session durations.
- **Automatic Alternatives Fallback:** When an exact search returns no matches,
  the GUI planner automatically queries `GET /v1/venues/alternatives` and
  annotates each relaxed candidate with the exact tradeoff (`time`, `maxKm`,
  `budget`, or `date`).
- **Scheduled Pickup Games & Bookmarked Favorites:** Users schedule chosen venues
  into local outings, generate copy-ready group invites with cost splits,
  bookmark favorite courts with private notes, and refresh live crowd status in
  one click.

## Desktop GUI

The desktop GUI requires Python with Tkinter support. If the import check
reports that `_tkinter` is missing, install Tk support for your Python version.
On macOS with Homebrew Python 3.15, run `brew install python-tk@3.15`.

From `client/`, activate the virtual environment and check that Python can
import Tkinter. Then launch the GUI.

```sh
source .venv/bin/activate
python -c 'import tkinter; print(tkinter.TkVersion)'
python -m naisa_client gui
# Use separate profiles for two client instances.
python -m naisa_client --profile laptop-a gui
python -m naisa_client --profile laptop-b gui
```

The GUI includes an **API Key...** setup dialog that supports both self-service
registration (`POST /v1/clients`) and pasting a pre-provisioned Cloud Run key.

## Independence from the service

The client is written in Python and talks to the service only over HTTP, using
the endpoints documented in [`docs/server/endpoints`](../docs/server/endpoints).
It shares no code with the Java service and never connects to its database. Any
other service that implements the same endpoints and response format
(`{"message", "data", "errorCode"}`) works with it: point `--base-url` at it.

## Build and run

Requires Python 3.10 or newer. From the repository root, run `cd client`. If you
are already in `client/`, start with the following commands.

```sh
python3 -m venv .venv
source .venv/bin/activate          # Windows: .venv\Scripts\activate
python -m pip install -r requirements.txt
python -m naisa_client --help
```

## Connect to the cloud service

By default the client uses our Cloud Run deployment:

```
https://naisa-api-573131169487.us-east4.run.app
```

If the team gives you an API key, save it to the `cloud` profile. Paste the key
at the prompt.

```sh
export NAISA_CLIENT_PROFILE=cloud
python -m naisa_client register --existing-key
python -m naisa_client show 18
```

Set `NAISA_CLIENT_PROFILE=cloud` in each new shell, or pass `--profile cloud`
before the command. When the deployment enables key issuance, `register` can
request a new key. `health` works without a key.

To use another service (for example a local one), set `NAISA_BASE_URL` or pass
`--base-url`:

```sh
export NAISA_BASE_URL=http://localhost:8080
python -m naisa_client health
```

## Example session

These commands use sport `3` (basketball) and venues from the Cloud Run catalog.

```sh
# Two players near Columbia want basketball (sport 3 on Cloud Run).
PLAY_DATE=$(python -c 'from datetime import date, timedelta; print(date.today() + timedelta(days=1))')
python -m naisa_client plan --sport 3 --date "$PLAY_DATE" --time 14:00 \
    --at 40.8075,-73.9626 --at 40.8100,-73.9500 --max-km 3

# Prefer quieter venues and allow crowd levels up to MODERATE.
python -m naisa_client plan --sport 3 --date "$PLAY_DATE" --time 14:00 \
    --at 40.8075,-73.9626 --at 40.8100,-73.9500 --max-km 3 --prefer quiet --max-crowd moderate

python -m naisa_client show 18
python -m naisa_client compare 2 7 18 --sport 3 --at 40.8400,-73.9000
python -m naisa_client crowd 7 --sport 3
```

Use `show <venueId>` to find the sport IDs for a venue. The service requires a
future date and time in New York. The client sends a default hourly budget of
`$1,000`. Use `--budget` to change it.

These commands save a crowd report and a review for venue `18`, and show how to
submit a new venue with an optional initial sport offering (`--sport`,
`--price`, `--indoor`/`--outdoor`, and optional `--lit`/`--no-lit`).

```sh
python -m naisa_client --user alice report 18 busy --sport 3
python -m naisa_client --user alice review 18 5 "Great lights, fair price." --sport 3
python -m naisa_client add-venue --name "Morningside Court" \
    --address "116th St & Morningside Dr, New York, NY" --at 40.8075,-73.9580 \
    --sport 3 --price 0 --outdoor --lit
```

## Multiple client instances

Each running copy of Venue Finder is a separate **client instance**:

1. On a service that issues keys, the client calls `POST /v1/clients` on first
   use. For a service that disables key issuance, use `register --existing-key`.
   The client saves the key to `~/.naisa-client/<profile>.json` for that
   service.
2. Each protected request sends `Authorization: Bearer <apiKey>`. The service
   maps the key to a client ID, so it knows which instance sent the request and
   which crowd reports, reviews, and venues came from which instance.
3. Inside one instance, different people are told apart by `--user`, which is
   sent as `externalUserId`. The service identifies a reporter or reviewer by
   **client ID + externalUserId**, so "alice" on laptop A and "alice" on laptop
   B are different reporters.
4. Each profile also keeps its own local workspace file
   (`~/.naisa-client/workspace_<profile>.json`) for saved squads, scheduled
   games, and bookmarked favorites. Two simultaneous GUI windows
   (`--profile laptop-a gui` and `--profile laptop-b gui`) keep separate API
   keys and independent local workspaces.

To simulate two instances on one machine, use separate keys in two profiles,
such as `--profile laptop-a` and `--profile laptop-b`. `whoami` shows the client
ID when registration supplied it.

API keys are never committed to the repository.

## Tests

```sh
python -m pytest tests -v
```

- [`tests/test_planner.py`](tests/test_planner.py): unit tests for the ranking
  logic. They always run and need no service.
- [`tests/test_store_and_scoring.py`](tests/test_store_and_scoring.py): unit
  tests for local squad/game/favorite persistence, invite formatting, travel
  fairness spread, review-aware scoring, and new API client calls.
- [`tests/test_e2e.py`](tests/test_e2e.py): end-to-end tests against a running
  test service with key issuance enabled. Set `NAISA_BASE_URL` to that service
  to run them. They register two instances, create a fresh venue, and check
  crowd reports, reviews, per-instance separation, and invalid inputs. To also
  test search and compare against existing venues, set `NAISA_E2E_SPORT_ID`,
  `NAISA_E2E_LAT`, and `NAISA_E2E_LON`, for example `3`, `40.84`, and `-73.90`.
  Each run creates one new venue.

The manual checklist and its recorded cloud results are in
[`E2E_CHECKLIST.md`](E2E_CHECKLIST.md). Use the demo procedure below to test
with existing keys on Cloud Run.

## Five-minute mentor demo

Before the meeting, check out the exact demo revision on both presenters'
laptops. Use different laptops and connect both to Cloud Run. Have all four team
members attend. Reserve a few minutes before the demo for setup and leave time
afterward for the mentor to drive.

An operator with database access provisions three keys, one for each presenter
and one for the mentor. On the PostgreSQL VM, the operator can run
`sudo -u postgres psql -d naisa` and execute this statement off-screen.

```sql
INSERT INTO clients (api_key)
SELECT gen_random_uuid()::text FROM generate_series(1, 3)
RETURNING id, api_key;
```

Record the three client IDs and give each person their own key privately. Each
presenter runs the following setup from `client/` before screen sharing.
Presenter B uses `demo-b` in place of `demo-a`. Paste the assigned key at the
prompt. Both presenters use the same Cloud Run URL.

```sh
source .venv/bin/activate
export NAISA_BASE_URL=https://naisa-api-573131169487.us-east4.run.app
export NAISA_CLIENT_PROFILE=demo-a
naisa() { python -m naisa_client "$@"; }
naisa register --existing-key
naisa health
naisa show 18
```

Presenter A creates a separate venue record for this run. Share the returned ID
with B and set `DEMO_VENUE` to that ID on both laptops. Use a fresh record for
each rehearsal so earlier reports do not affect the count. This example omits
sport fields, so omit `--sport` when reporting on it (or include `--sport`,
`--price`, and `--indoor`/`--outdoor` to create a venue with an initial sport
offering).

```sh
naisa add-venue --name "NAISA Mentor Demo $(date +%Y%m%d-%H%M%S)" \
  --address '116th St & Broadway, New York, NY' --at 40.8075,-73.9626
```

Both presenters can drive the same workflow either from the CLI steps below or
from the desktop GUI (`python -m naisa_client --profile demo-a gui` and
`--profile demo-b gui`), which also demonstrates saved squads, travel fairness
spread, review-aware scoring, automatic alternatives fallback, local game
scheduling with cost-split invites, and favorite venue crowd refresh.

1. **0:00-0:45.** Show both laptops on screen and run `naisa health` on both (or
   click **Health** in both GUI windows). Explain that the same Cloud Run
   service receives requests under two client IDs. Display the deployment URL
   and the two IDs, with keys kept private.
2. **0:45-2:00.** Presenter A runs the basketball `plan` example above (or clicks
   **Find & Rank Venues** in GUI Tab 2, then schedules a game and copies the
   cost-split invite in Tab 3). Explain that the client searches for multiple
   players, checks live crowd and reviews, and ranks the results. Presenter B
   runs `naisa compare 18 21 --sport 3 --at 40.8075,-73.9626` (or GUI Tab 4
   **Compare**) during the same interval.
3. **2:00-3:30.** Show `naisa crowd "$DEMO_VENUE"` on the fresh venue. It should
   show `0 reports` and `UNKNOWN`. On a shared countdown, A runs
   `naisa --user demo-player report "$DEMO_VENUE" light` and B runs
   `naisa --user demo-player report "$DEMO_VENUE" busy` (or uses **Report
   Crowd** from both GUI windows). Both commands save reports. Read crowd status
   again. Expect `MODERATE`, `2 reports`, and `LIVE`. The identical user name
   still counts twice because the client IDs differ.
4. **3:30-4:30.** A runs
   `naisa --user demo-player review "$DEMO_VENUE" 5 "Clear court"` twice. B runs
   `naisa --user demo-player review "$DEMO_VENUE" 3 "Limited seating"` (or uses
   **Leave Review** in the GUI). A gets the same review ID twice. B gets a
   different ID.
5. **4:30-5:00.** Give the mentor the tagged source and the drive instructions
   below. Let the mentor run the commands or launch the GUI independently.

Tag the exact source shown on GitHub. The demo tag can differ from the T4
submission tag. After the demo, one team member enters the date and approximate
time of the completed demo in CourseWorks.

### Mentor drive

Check out the demo tag, open `client/`, and follow
[Build and run](#build-and-run). Use the key the team provided for your client.
Paste it only at the prompt.

```sh
export NAISA_BASE_URL=https://naisa-api-573131169487.us-east4.run.app
export NAISA_CLIENT_PROFILE=mentor
python -m naisa_client register --existing-key
python -m naisa_client health
python -m naisa_client show 18
python -m naisa_client compare 18 21 --sport 3 --at 40.8075,-73.9626
```

Expect `is up`, the details for Rev. T. Wendell Foster Park, and a comparison
table for two venues. Next, run the basketball `plan` example and change
`--prefer` to `close` or `quiet` to change the ranking weights, or launch the
desktop GUI with `python -m naisa_client --profile mentor gui` to try saved
squads, alternatives fallback, scheduled game invites, and favorites. To try a
write, use the demo venue ID supplied by the team and run
`python -m naisa_client --user mentor report <venue-id> moderate`. Run
`python -m naisa_client crowd <venue-id>` again. The service counts your report
for two hours.

### Repeatable end-to-end checks

Record the revision, date, tester, and result for each check before the demo.
Use the [example session](#example-session) and the two-laptop procedure above
for the inputs and expected outcomes.

1. Run `health`, `show 18`, and `compare 18 21` with the options above.
2. Run the first `plan` example. Expect up to three ranked results for two
   players. Substitute `search` for `plan` in the same command. Expect a table
   of venues. Repeat `search` with `--max-km 0`. Expect no matches.
3. Use `add-venue` as shown above and run `naisa show "$DEMO_VENUE"`. Expect the
   new name with empty sports and opening hours. Then run `add-venue` with
   `--sport 3 --price 20 --outdoor --lit` and verify `show` lists sport `3` at
   `$20.00/hour`.
4. Repeat the two-client crowd and review steps. After the two crowd reports,
   submit a second report from A with the same user name. The count stays `2`
   because crowd status uses the latest report from each client and user.
5. Run `naisa show 999999999`. Expect `404 venue.not_found`. Run
   `naisa review "$DEMO_VENUE" 6 "Out of range"`. Expect
   `400 request.validation_failed`. Both commands exit with status `1`.
6. Launch `python -m naisa_client --profile demo-a gui` and verify the GUI
   checklist (`G1`–`G6`) in [`E2E_CHECKLIST.md`](E2E_CHECKLIST.md): squad
   persistence across restarts, ranked venue search with fairness/reviews,
   automatic alternatives fallback, scheduled game invite copy, favorite live
   crowd refresh, and venue creation with an optional sport offering.
