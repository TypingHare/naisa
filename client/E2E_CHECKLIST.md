# Venue Finder end-to-end checklist

Run these steps against the cloud service before each demo or release. Record
the date, tester, commit, and result of each step. Steps 1–9 run on one machine;
step 10 needs two machines.

<!-- Authors: Emily Wang, Claude Code -->

## Setup

```sh
cd client && source .venv/bin/activate
export NAISA_BASE_URL=https://naisa-api-573131169487.us-east4.run.app
export NAISA_CLIENT_HOME=$(mktemp -d)   # start with no saved keys
alias naisa="python -m naisa_client"
```

## Steps

| #   | Command                                                                                                                                             | Expected outcome                                                                                      | Pass? |
| --- | --------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- | ----- |
| 1   | `naisa health`                                                                                                                                      | `Service at ... is up.`                                                                               |       |
| 2   | `naisa --profile a register`                                                                                                                        | `Registered instance 'a' as client <A>`                                                               |       |
| 3   | `naisa --profile b register`                                                                                                                        | `Registered instance 'b' as client <B>`, and B ≠ A                                                    |       |
| 4   | `naisa --profile a add-venue --name "E2E Court" --address "116th St & Broadway" --at 40.8075,-73.9626`                                              | `Venue <V> created.`                                                                                  |       |
| 5   | `naisa --profile a show <V>`                                                                                                                        | Name `E2E Court`, empty sports and opening hours                                                      |       |
| 6   | `naisa --profile a --user alice report <V> light` then `naisa --profile b --user alice report <V> busy`                                             | Two `Crowd report ... saved` lines                                                                    |       |
| 7   | `naisa --profile a crowd <V>`                                                                                                                       | `MODERATE`, `2 reports` (same user name, different instances)                                         |       |
| 8   | `naisa --profile a --user alice review <V> 5 "Great"` twice, then `naisa --profile b --user alice review <V> 3 "Okay"`                              | Instance A prints the same review ID twice; instance B prints a different ID                          |       |
| 9a  | `naisa --profile a show 999999999`                                                                                                                  | `Error: HTTP 404 venue.not_found`, exit code 1                                                        |       |
| 9b  | `naisa --profile a review <V> 6 "x"`                                                                                                                | `Error: HTTP 400 request.validation_failed`                                                           |       |
| 9c  | `naisa --profile a report <V> loud`                                                                                                                 | Rejected by the client: `invalid choice: 'LOUD'`                                                      |       |
| 9d  | `naisa --profile a search --at abc --sport 1 --date 2027-06-01 --time 18:00 --max-km 2`                                                             | Rejected by the client: `expected LAT,LON`                                                            |       |
| 10  | On **two laptops**, each with a fresh `NAISA_CLIENT_HOME`, run `naisa register` at the same time, then `naisa --user alice report <V> busy` on both | Different client IDs; `naisa crowd <V>` on either laptop shows the two new reports counted separately |       |

## Seeded-data steps (optional)

Use a location and sport that exist in the cloud database.

| #   | Command                                                                                            | Expected outcome                                             | Pass? |
| --- | -------------------------------------------------------------------------------------------------- | ------------------------------------------------------------ | ----- |
| 11  | `naisa search --sport <S> --date <tomorrow> --time 18:00 --max-km 5 --budget 100 --at <LAT,LON>`   | A table of venues, or `No venues match ...`                  |       |
| 12  | `naisa compare <V1> <V2> --sport <S> --at <LAT,LON>`                                               | Table plus nearest / cheapest / least crowded IDs            |       |
| 13  | `naisa compare <V1> <V1> --sport <S> --at <LAT,LON>`                                               | `Error: HTTP 400 request.validation_failed` (duplicate IDs)  |       |
| 14  | `naisa plan --sport <S> --date <tomorrow> --time 18:00 --max-km 3 --at <LAT,LON> --at <LAT2,LON2>` | `Top N of M venues for 2 players`, ranked by ascending score |       |
| 15  | `naisa --user alice report <V1> packed --sport <S>`, then repeat step 14 with `--prefer quiet`     | `<V1>` shows `PACKED` and moves down the ranking             |       |
| 16  | Step 14 with `--max-crowd moderate`                                                                | `<V1>` (PACKED) is no longer listed                          |       |
| 17  | Step 14 with `--indoor`                                                                            | Only venues with `INDOOR yes` are listed                     |       |
| 18  | Step 14 with `--max-km 0.01`                                                                       | `No venues are within reach of every member ...`             |       |
