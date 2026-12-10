# Venue Finder end-to-end checklist

For a new run, follow the
[repeatable checks](README.md#repeatable-end-to-end-checks) and the
[two-laptop demo](README.md#five-minute-mentor-demo). Cloud Run requires an
existing key for each profile. Record the date, tester, revision, and result.

<!-- Authors: Emily Wang, Claude Code, Vincent Lai, Gemini -->

## Submission branch preflight

On December 7, 2026, Codex ran these checks on `585bcbd` with the staged CLI
cleanup (`cli.py` Git blob `b9000f0`).

- Cloud Run accepted an existing key entered at the prompt. `health`, `show`,
  `search`, `compare`, `plan`, and `crowd` worked. `plan` ranked three venues
  for two players. Requesting a missing venue with `show` returned
  `404 venue.not_found`.
- All 22 client tests passed against disposable PostgreSQL. With key issuance
  disabled on that same local service, concurrent reports from two clients using
  the same user name counted separately. Clients got different review IDs, and a
  third profile ran the mentor commands.
- The live two-laptop rehearsal and the actual mentor drive are still pending.

## Desktop GUI and client-owned workflow checks

Use these steps before the mentor demo to verify the Pickup Squad Organizer
desktop GUI (`python -m naisa_client gui`) and the optional sport offering on
venue submission (`POST /v1/venues`).

| #   | Action                                                                                                                                                                   | Expected outcome                                                                                                                           | Pass?   |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------ | ------- |
| G1  | Launch `python -m naisa_client --profile demo-a gui` and `--profile demo-b gui`; set keys via **API Key...**; click **Health** in both windows                           | Both windows show `Service is up` and maintain separate local files (`workspace_demo-a.json` and `workspace_demo-b.json`)                 | Pending |
| G2  | Tab 1 (**Squads & Roster**): create a squad, add players with lat/lon coordinates, save, close, and reopen the GUI                                                       | Saved squad, preferences, and player roster reload cleanly from `~/.naisa-client/workspace_<profile>.json`                                 | Pending |
| G3  | Tab 2 (**Game Night Planner**): click **Find & Rank Venues**, then select a row and click **Inspect Details & Reviews**                                                  | Table shows `Score`, `$/Player`, `Max km`, `Spread`, live `Crowd`, and `Rating`; detail pane displays venue sports and recent reviews      | Pending |
| G4  | Tab 2: set tight `Max km` or `Budget` so exact search returns no venues, keep **Auto-search alternatives** checked, and run **Find & Rank Venues**                       | Planner calls `GET /v1/venues/alternatives` and displays relaxed candidates annotated with `Alt: ...` tradeoffs                            | Pending |
| G5  | Tab 2 → Tab 3 (**Games & Favorites**): click **Bookmark Favorite** and **Schedule Pickup Game**, then click **Copy Invite** and **Refresh Live Crowd**                   | Clipboard contains formatted invite with total and per-player split; favorites table updates with live crowd status and report counts      | Pending |
| G6  | Tab 4 (**Compare & Add Venue**): click **Use Squad Midpoint** + **Compare**, then submit a venue with `Sport ID`, `$/Hour`, `Indoor`, and `Lighting`; report & review it | Comparison table populates; created venue appears in `show` / details with the sport offering; reports from `demo-a` and `demo-b` count 2 | Pending |

## Earlier Cloud Run checklist

The setup, commands, and results below record the earlier run with the client
revision listed under [Last run](#last-run).

### Setup

```sh
cd client && source .venv/bin/activate
export NAISA_BASE_URL=https://naisa-api-573131169487.us-east4.run.app
export NAISA_CLIENT_HOME=$(mktemp -d)   # start with no saved keys
alias naisa="python -m naisa_client"
```

### Steps

| #   | Command                                                                                                                                             | Expected outcome                                                                                      | Pass?   |
| --- | --------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- | ------- |
| 1   | `naisa health`                                                                                                                                      | `Service at ... is up.`                                                                               | Pass    |
| 2   | `naisa --profile a register`                                                                                                                        | `Registered instance 'a' as client <A>`                                                               | Blocked |
| 3   | `naisa --profile b register`                                                                                                                        | `Registered instance 'b' as client <B>`, and B ≠ A                                                    | Blocked |
| 4   | `naisa --profile a add-venue --name "E2E Court" --address "116th St & Broadway" --at 40.8075,-73.9626`                                              | `Venue <V> created.`                                                                                  | Blocked |
| 5   | `naisa --profile a show <V>`                                                                                                                        | Name `E2E Court`, empty sports and opening hours                                                      | Blocked |
| 6   | `naisa --profile a --user alice report <V> light` then `naisa --profile b --user alice report <V> busy`                                             | Two `Crowd report ... saved` lines                                                                    | Blocked |
| 7   | `naisa --profile a crowd <V>`                                                                                                                       | `MODERATE`, `2 reports` (same user name, different instances)                                         | Blocked |
| 8   | `naisa --profile a --user alice review <V> 5 "Great"` twice, then `naisa --profile b --user alice review <V> 3 "Okay"`                              | Instance A prints the same review ID twice; instance B prints a different ID                          | Blocked |
| 9a  | `naisa --profile a show 999999999`                                                                                                                  | `Error: HTTP 404 venue.not_found`, exit code 1                                                        | Pass    |
| 9b  | `naisa --profile a review <V> 6 "x"`                                                                                                                | `Error: HTTP 400 request.validation_failed`                                                           | Pass    |
| 9c  | `naisa --profile a report <V> loud`                                                                                                                 | Rejected by the client: `invalid choice: 'LOUD'`                                                      | Pass    |
| 9d  | `naisa --profile a search --at abc --sport 1 --date 2027-06-01 --time 18:00 --max-km 2`                                                             | Rejected by the client: `expected LAT,LON`                                                            | Pass    |
| 10  | On **two laptops**, each with a fresh `NAISA_CLIENT_HOME`, run `naisa register` at the same time, then `naisa --user alice report <V> busy` on both | Different client IDs; `naisa crowd <V>` on either laptop shows the two new reports counted separately | Blocked |

### Seeded-data steps (optional)

Use a location and sport that exist in the cloud database.

| #   | Command                                                                                            | Expected outcome                                             | Pass? |
| --- | -------------------------------------------------------------------------------------------------- | ------------------------------------------------------------ | ----- |
| 11  | `naisa search --sport <S> --date <tomorrow> --time 18:00 --max-km 5 --budget 100 --at <LAT,LON>`   | A table of venues, or `No venues match ...`                  | Pass  |
| 12  | `naisa compare <V1> <V2> --sport <S> --at <LAT,LON>`                                               | Table plus nearest / cheapest / least crowded IDs            | Pass  |
| 13  | `naisa compare <V1> <V1> --sport <S> --at <LAT,LON>`                                               | `Error: HTTP 400 request.validation_failed` (duplicate IDs)  | Pass  |
| 14  | `naisa plan --sport <S> --date <tomorrow> --time 18:00 --max-km 3 --at <LAT,LON> --at <LAT2,LON2>` | `Top N of M venues for 2 players`, ranked by ascending score | Pass  |
| 15  | `naisa --user alice report <V1> packed --sport <S>`, then repeat step 14 with `--prefer quiet`     | `<V1>` shows `PACKED` and moves down the ranking             | Pass  |
| 16  | Step 14 with `--max-crowd moderate`                                                                | `<V1>` (PACKED) is no longer listed                          | Pass  |
| 17  | Step 14 with `--indoor`                                                                            | Only venues with `INDOOR yes` are listed                     | Pass  |
| 18  | Step 14 with `--max-km 0.01`                                                                       | `No venues are within reach of every member ...`             | Pass  |

### Last run

- **Date:** Dec. 7, 2026
- **Tester:** Emily Wang
- **Client commit:** d9313a2 (`feat/client`)
- **Service:** `https://naisa-api-573131169487.us-east4.run.app`

Issuing API keys (`POST /v1/clients`) is turned off on the cloud service, so
`register` cannot create new instances there. For this run, profiles `a` and `b`
used two existing API keys (clients 1 and 2) instead of registering. Step 2 then
printed `Instance 'a' is already client 1.`, and steps 2–8 and 10, which need
new instances or a new venue, are marked Blocked.

Notes on the steps that ran:

- **9b:** used venue 7 instead of `<V>`.
- **11–18:** sport 3 (Basketball), `<V1>` = 7 (Claremont Park), `<V2>` = 2
  (Crotona Park), members at `40.8400,-73.9000` and `40.8300,-73.9200`, date
  2026-12-08.
- **15:** venue 7 became `PACKED` (score 3.67, 3 reports) and moved from first
  to last with `--prefer quiet`.
- **16:** 7 of 9 venues listed; venue 7 (PACKED) and venue 18 (BUSY) were
  dropped.
- **17:** no indoor basketball venues are near this location, so the client
  printed `9 venues found, but none match your filters.`

Crowd reports from two instances were also checked with the existing keys on
venue 7, sport 3. A report from each instance was counted separately, including
when both used the end-user name `alice`, and a newer report from the same
reporter replaced the older one. Steps 6–7 should still be run as written once
`register` works on the cloud.
