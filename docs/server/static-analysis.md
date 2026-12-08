# Static Analysis

Authors: Vincent Lai, Gemini

This document describes the bug-finding static analysis tools and rulesets
configured for the Naisa backend (`server/`). Style checking is configured
separately via Checkstyle (`server/.checkstyle.xml`) and PMD code-style rules
(`server/.pmd/ruleset.xml`).

## Tools and rulesets

1. **SpotBugs** (`com.github.spotbugs:spotbugs-maven-plugin:4.10.5.0` in
   `server/pom.xml`):
    - Effort: `Max`
    - Threshold: `Low` (reports low-, medium-, and high-confidence bugs)
    - Outputs: XML (`server/target/spotbugsXml.xml`) and HTML
      (`server/target/spotbugs.html`)
    - Exclusion filter: `server/.spotbugs-exclude.xml`
2. **PMD bug-finding ruleset** (`org.apache.maven.plugins:maven-pmd-plugin`
   `3.28.0` / PMD `7.17.0` using `server/.pmd/bug-ruleset.xml`):
    - `category/java/errorprone.xml` — null dereferences, string/numeric bugs,
      resource leaks, and common runtime pitfalls
    - `category/java/bestpractices.xml` — unused variables/methods, dead code,
      and unsafe API usage
    - `category/java/multithreading.xml` — unsynchronized shared state and
      thread-safety defects
    - `category/java/security.xml` — insecure configuration and injection risks

## Make targets

The static analysis targets are defined in `server/Makefile` and differ by
whether they fail on findings:

- `make static-analysis`: Runs both SpotBugs and PMD bug-finding reports without
  failing the build; use this to capture a baseline report.
- `make spotbugs`: Generates the SpotBugs XML/HTML reports without failing the
  build.
- `make spotbugs-check`: Verification gate for local checks and CI; fails the
  build if any unexcluded SpotBugs bug remains.
- `make pmd-bugs`: Generates the PMD bug-finding report using
  `server/.pmd/bug-ruleset.xml` without failing the build.

## Before-and-after report workflow

Once all feature PRs are merged into `main`:

1. Capture the **before** reports on unmodified `main`:

    ```sh
    cd server
    make static-analysis
    mkdir -p ../submissions/t4/reports/static-analysis/before
    cp target/spotbugsXml.xml target/spotbugs.html target/pmd.xml \
        ../submissions/t4/reports/static-analysis/before/
    ```

2. Inspect and fix the reported bugs in the codebase (and rerun unit and
   integration tests).
3. Capture the clean **after** reports and verify `spotbugs:check` passes:

    ```sh
    cd server
    make spotbugs-check
    make static-analysis
    mkdir -p ../submissions/t4/reports/static-analysis/after
    cp target/spotbugsXml.xml target/spotbugs.html target/pmd.xml \
        ../submissions/t4/reports/static-analysis/after/
    ```

4. Review remaining findings before updating the CI baseline. The T4 before
   and after reports are in the
   [submission evidence](../../submissions/t4/reports/README.md#static-bug-analysis).

## Excluded and disabled checks

### `server/.spotbugs-exclude.xml`

No detectors or bug patterns are excluded by default. If a false positive is
ever suppressed here or via `@SuppressFBWarnings`, add an inline comment and a
written justification in this section.

### `server/.pmd/ruleset.xml` (existing style ruleset)

The code-style ruleset excludes five stylistic rules that conflict with the
project's Spring Boot and Java conventions:

- `ShortClassName`: Allows concise domain and utility names such as `Iters` or
  `Beans`.
- `AtLeastOneConstructor`: Entity, DTO, VO, and Spring `@Configuration` classes
  rely on default no-argument constructors (`@JavaBean` convention).
- `OnlyOneReturn`: Early returns reduce nesting and improve readability in
  service validation and interceptor methods.
- `ShortVariable`: Permits idiomatic short names such as `it` (required by
  `server/AGENTS.md` for `Beans.create`), `id`, and catch parameters `e`.
- `LongVariable`: Permits descriptive names for Spring repositories, services,
  and configuration constants (`authorizationHeaderPrefixLength`).
