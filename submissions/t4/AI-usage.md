# AI Usage

## Vincent Lai

### Nov. 15-18, 2026: Database seeders

Used Codex (Astra-xhigh) to review
[PR #92](https://github.com/TypingHare/naisa/pull/92) and complete the remaining
database seeders for [issue #89](https://github.com/TypingHare/naisa/issues/89).
I instructed Codex to follow the existing client and venue seeder format. Codex
generated seeders for sports, venue sports, opening intervals, reviews, and
crowd reports, using `DatabaseSeeder<T>`, separate
`generateEntities(seed, count)` and `seed(entities)` methods, reproducible Faker
data, dependency-ordered priorities, and repository insertion with logging.
Generated Java files include `Vincent Lai, Codex` author attribution. I
committed the implementation and opened
[PR #93](https://github.com/TypingHare/naisa/pull/93).

Codex checked foreign-key relationships, distinct venue-sport pairs, valid
rating and crowd-level values, and opening times before closing times. It
verified that startup populated all seven application tables with 100 rows each
in a disposable PostgreSQL database, and ran formatting, Checkstyle, and PMD
checks. This completed seeder coverage for all application tables while
preserving the existing client and venue seeder structure.

Token usage below is a cumulative snapshot for this conversation recorded on
November 18, 2026, at 15:29:45 America/New_York (20:29:45 UTC). It includes the
seeder work, follow-up discussion, and initial report preparation, but excludes
work after that snapshot. Cached input is included in input tokens, and
reasoning output is included in output tokens; neither is added again to the
total.

```text
input_tokens            : 4486320
cached_input_tokens     : 4145280
cache_write_input_tokens: 0
output_tokens           : 27133
reasoning_output_tokens : 8281

total_tokens            : 4513453
uncached_input_tokens   : 341040
```

Source: this conversation's recorded Codex token-count events. This is a
snapshot, not a final session total or a count of unique words in the context
window.

### Dec. 6, 2026: Ops 8–9 tests, docs, and static analysis setup

- **Tool:** Google Antigravity / Gemini (`Gemini 4 Neon`), accessed via
  [Google Antigravity](https://antigravity.google/).
- **Purpose:**
    1. Added API integration tests for `POST /v1/venues`,
       `POST /v1/venues/{venueId}/reviews`, and
       `GET /v1/venues/{venueId}/reviews` (`CreateVenueIntegrationTest` and
       `VenueReviewIntegrationTest`), and removed duplicated review integration
       tests from `VenueIntegrationTest`.
    2. Completed unit, database-constraint/query, and seeder persistence tests
       in `VenueSubmissionServiceTest`, `DatabaseRepositoryTest`, and
       `DatabaseSeederTest` without adding redundant helper methods.
    3. Updated endpoint documentation (`docs/server/endpoints/create-venue.md`,
       `docs/server/endpoints/rate-venue.md`) with call-order constraints and
       per-endpoint error scopes, and documented equivalence partitions in
       `docs/server/testing/`.
    4. Configured SpotBugs (`spotbugs-maven-plugin`) and a dedicated PMD
       bug-finding ruleset (`server/.pmd/bug-ruleset.xml`) on a separate branch
       (`Vincent/static-analysis`) with setup instructions in
       `docs/server/static-analysis.md`.
- **Attribution:** Modified and created Java classes/methods carry
  `@author Vincent Lai, Gemini` while preserving prior contributors' tags.
- **Prompts:**

  > look at our iteration 2 requirements. Can you help me check what are we
  > missing for full credit? Our service is a sports venue finder.

  > help me pull from remote repository. make sure to save my local updates as
  > well. then, check if any updates are made to fill the rubric, and update the
  > to-do list

  > I want you to help me do the following:
  > 1. add API testing for POST /v1/venues, GET /v1/venues/{venueID}/reviews,
  >    and POST /v1/venues/{venueID}/reviews.
  > 2. Document my new Operations 8 and 9, addVenue and rateVenue.
  > 3. add a real bug-finder tool and document it.
  > 4. I am responsible for the addVenue and rateVenue operations, as well as
  >    the database structure and the database seeders. add appropriate and
  >    necessary tests for them. please don't fill the codebase with redundant
  >    functions. If two functions are different merely in the paramaters, just
  >    write a general function and call this function with different
  >    parameters.
  > 5. Document my AI-usage in AI-usage.md
  > 6. Remember for everything you changed we need to add mine and your @author
  >    tags, so @author Vincent Lai, Gemini, and leave the other people's names
  >    who have worked on the same piece of code.

- **Token / quota usage:** Less than 1% of weekly $20 Google AI Pro Plan.
  Antigravity does not keep count of token usage.

### Dec. 7, 2026: Endpoint call-order constraints documentation

- **Tool:** Google Antigravity / Gemini, accessed via
  [Google Antigravity](https://antigravity.google/).
- **Purpose:** Added `## Call-order constraints` sections to the seven
  remaining endpoint documents (`issue-key.md`, `search-venues.md`,
  `search-alternatives.md`, `get-venue.md`, `compare-venues.md`,
  `report-crowd.md`, and `get-crowd-status.md`) on `t4-submission` so all nine
  endpoint docs specify API key prerequisites, required prior records, and
  downstream call flow.
- **Prompts:**

  > Can you work on fixing these documentations? [referencing missing
  > `## Call-order constraints` across the 7 remaining endpoint docs]

  > work on the t4-submission branch

  > remember to add this history to AI-usage.md

- **Token / quota usage:** Part of the Dec. 6–7 Google Antigravity / Gemini
  session on the $20 Google AI Pro plan (raw token counts are not exposed by
  the plan; confirm final weekly percentage before tagging).

### Dec. 7–9, 2026: Client Pickup Squad Organizer features, desktop GUI, and docs

- **Tool:** Google Antigravity / Gemini, accessed via
  [Google Antigravity](https://antigravity.google/).
- **Purpose:** Expanded Venue Finder beyond a thin CLI wrapper by adding
  client-owned local state and multi-endpoint decision logic plus a Tkinter
  desktop GUI on `t4-submission`:
  1. Added `client/naisa_client/store.py` for per-profile local workspace
     persistence (`workspace_<profile>.json`) covering saved squads/rosters,
     bookmarked favorite venues, scheduled pickup games, squad centroid
     calculation, and copy-ready invite formatting.
  2. Extended `client/naisa_client/planner.py` with travel fairness spread,
     review-aware scoring, per-player cost splits, and alternatives tradeoff
     summaries, and added `search_alternatives` and `get_reviews` to
     `client/naisa_client/api.py`.
  3. Built the 4-tab Tkinter desktop GUI in `client/naisa_client/gui.py`, wired
     the `gui` subcommand into `client/naisa_client/cli.py`, and added unit
     tests in `client/tests/test_store_and_scoring.py`.
  4. Updated `README.md`, `client/README.md`, and `client/E2E_CHECKLIST.md`
     with desktop GUI instructions, multi-instance workspace isolation, and
     end-to-end demo checks.
- **Attribution:** Modified and created Python and Markdown files carry
  `Vincent Lai, Gemini` while preserving prior contributors' attributions.
- **Prompts:**

  > currently, it looks like our client is only passing parameters to our
  > service, without anything of it's own, which is going to cause our points.
  > Can you suggest updates to it so its more than just a frontend of our APIs?
  > Also create a GUI for it.

  > work on the t4-submission branch instead of main

  > make sure you update all documents related to clients and AI-usage.md

- **Token / quota usage:** Part of the Google Antigravity / Gemini session on
  the $20 Google AI Pro plan (raw token counts are not exposed by the plan;
  confirm final weekly percentage before tagging).

### Dec. 9, 2026: Optional sport offering support on `POST /v1/venues` (`addVenue`)

- **Tools:** Claude and Gemini, accessed via
  [Google Antigravity](https://antigravity.google/).
- **Purpose:** Added optional initial sport offering support (`sportId`,
  `hourlyPrice`, `isIndoor`, and optional `hasLighting`) to `POST /v1/venues`
  end to end on `t4-submission`:
  1. **Server (`Vincent Lai, Claude`):** Extended `CreateVenueRequest`,
     `VenueException`, `VenueService`, and `VenueController` to validate
     sport-offering field consistency, verify `sportId` exists (`404
     sport.not_found`) before saving, and persist `Venue` and `VenueSport`
     atomically. Added unit tests in `VenueSubmissionServiceTest` and 16
     integration tests in `CreateVenueSportIntegrationTest`, and updated
     `docs/server/endpoints/create-venue.md` and
     `docs/server/testing/create-venue.md`.
  2. **Verification & Client (`Vincent Lai, Gemini`):** Verified the server
     changes against Spotless, Checkstyle, PMD, and `spotbugs:check` (0 new
     findings against `submissions/t4/reports/spotbugs-after.xml`), then added
     optional sport offering parameters to `NaisaApi.create_venue`, CLI
     `add-venue` (`--sport`, `--price`, `--indoor`/`--outdoor`,
     `--lit`/`--no-lit`), GUI Tab 4 (`Add Missing Venue`), client unit tests in
     `client/tests/test_store_and_scoring.py`, and client documentation.
- **Prompts:**

  > for addVenue, it seems like we don't include sportID in the parameters. Can
  > you add that for me real quick and update corresponding documents?

- **Token / quota usage:** Part of the Dec. 9 Google Antigravity session (raw
  token counts are not exposed by the plan; confirm final weekly percentage
  before tagging).

## Emily Wang

I used Claude Code (model `claude-opus-5-5`, Claude Opus 5.5), Anthropic's
coding agent, from the VS Code extension (<https://claude.com/claude-code>).

For each of my iteration 2 tasks, I defined what the work needed to do based on
the T4 requirements and our task split, then wrote the basic logic and code, and
had Claude Code refine the final implementation. I reviewed the results, asked
for changes where the logic was wrong or content was missing, and did the final
review before pushing each branch and opening the PRs.

Code and documents that Claude Code generated or refined are marked with
`@author Emily Wang, Claude Code` in Java and `Authors: Emily Wang, Claude Code`
in the client's Python and Markdown files, following
[the team's convention](../../docs/server/development.md).

### Nov. 29 – Dec. 7, 2026: Client, integration tests, and documentation

- **Venue Finder client (PRs #105 and #106).** A CLI client that ranks venues
  for a group using our search and crowd-status endpoints. Claude Code refined
  the client logic and generated its unit tests, end-to-end tests, and manual
  checklist. After reviewing it, I had the package and app renamed and moved the
  tests into a separate PR.
- **Integration tests and equivalence partitions (PR #107).** Integration tests
  for Compare Venues, Report Crowd, and Get Crowd Status, and documents that map
  each input partition to its tests. When the partitions were documented, some
  inputs were not tested yet, such as non-numeric and non-positive IDs, so tests
  were added for them.
- **Compare venues API doc (PR #108).** Updated the response fields in
  `compare-venues.md` to match the code.
- **Cloud end-to-end run.** Ran the client against the cloud service with two
  client instances and recorded the results in `client/E2E_CHECKLIST.md`.

### Prompts

Representative prompts, grouped by task:

- Client
    - "Plan the design of the client, then write its directory structure and
      code."
    - "Check whether the CLI meets the T4 client requirements."
- Tests
    - "Review the codebase and find the simplest way to write integration tests
      for Ops 5–7."
    - "Write unit tests for the crowd status calculation and the crowd level
      scores."
    - "Write the equivalence partition documents for Ops 5–7."
- Compare Venues logic
    - "Compare Venues does not rank the three dimensions together. Distance,
      price, and crowd level are each ranked separately."
    - "If Compare Venues used `crowdLevelScore` after averaging, wouldn't every
      venue get the same value? Check how Op 5 uses the Op 7 calculation."
    - "Update `compare-venues.md` to match the implementation."
- Cloud testing
    - "Run the client's `compare`, `plan`, and `report` commands against the
      cloud service, then fill in the E2E checklist."

### Token usage

Claude Code token counts for the period above, summed from the local session log
on Dec. 7, 2026 at 21:09 UTC. Cache reads and writes are included in the input
total. The log is one long conversation, so the cache read count is high.

```text
input_tokens                : 1225
cache_creation_input_tokens : 3012416
cache_read_input_tokens     : 118509485
total_input_tokens          : 121523126
output_tokens               : 450661
total_tokens                : 121973787
```

## Andrew Hsu

### Dec. 7, 2026: Cloud checks, client setup, demo rehearsal, and static analysis

I used [OpenAI Codex](https://developers.openai.com/learn/codex) in the desktop
app to diagnose the disabled key registration route, test deployed endpoints,
and help the client use an existing key. Codex also compared the T4 and T5
rubrics with the repository, ran the service tests, and rehearsed the client
workflow with separate profiles in a disposable environment. The client code
changes are attributed to Andrew Hsu and Codex in `client/naisa_client/cli.py`.
Codex also added the alternative search tests in `GroupVenueSearchTest.java`
and measured branch coverage with JaCoCo. The test class records its attribution.
Codex ran the SpotBugs baseline, added test database regression cases, fixed
findings, and verified the static analysis check that runs in CI.

Prompt excerpts and summaries from this session:

- The Cloud Run POST to `/clients` returned not found. Check if key issuance
  being disabled explains that response.
- Use a key supplied privately to test the other endpoints.
- Diagnose why the commands in `client/README.md` fail, including the `plan`
  command that reports `404 request.not_found`.
- "I want to make sure we are covering everything in the rubric and that we have
  a setup to efficiently demo to our project mentor."
- "Can you create tests to reach the 80% branch coverage? Please follow strict
  code quality standards"
- "Can we complete the next step of the requirements for T4?"

The Codex session recorded this cumulative snapshot at 20:40:47 UTC on December
7, 2026. Input includes cached input. Output includes reasoning tokens. The
count covers this session through that event.

```text
input_tokens            20,708,999
cached_input_tokens     20,374,528
cache_write_input_tokens         0
output_tokens               67,089
reasoning_output_tokens     26,213
total_tokens            20,776,088
```
