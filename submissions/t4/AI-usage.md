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

### Nov. 29 – Dec. 5, 2026: Client, integration tests, and documentation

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

### Token usage

Claude Code token counts for the period above, summed from the local session log
on Dec. 5, 2026 at 03:09 UTC. Cache reads and writes are included in the input
total. The log is one long conversation, so the cache read count is high.

```text
input_tokens                : 1041
cache_creation_input_tokens : 2690946
cache_read_input_tokens     : 109295508
total_input_tokens          : 111987495
output_tokens               : 395876
total_tokens                : 112383371
```
