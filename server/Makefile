MVN = ./mvnw

.PHONY: all format lint spotbugs spotbugs-check spotbugs-new-findings pmd-bugs static-analysis \
	run-unit-tests run-integration-tests test unit-coverage coverage start \
	stop run-test download-sources clean run-stress-test

# Alias for `run-test`.
all: run-test

# Format all Java files using Spotless.
# See: https://github.com/diffplug/spotless
format:
	$(MVN) spotless:apply

# Lint all Java files.
lint:
	$(MVN) checkstyle:check
	$(MVN) pmd:check -Dpmd.printFailingErrors=true

# Run SpotBugs bug detection and generate XML/HTML reports without failing.
spotbugs:
	$(MVN) test-compile spotbugs:spotbugs

# Run SpotBugs and fail if any bugs remain.
spotbugs-check:
	$(MVN) test-compile spotbugs:check

# Fail on findings absent from the reviewed report.
spotbugs-new-findings:
	$(MVN) --batch-mode compile spotbugs:check \
		-Dspotbugs.excludeBugsFile="$(CURDIR)/../submissions/t4/reports/spotbugs-after.xml"

# Run PMD with the dedicated bug-finding ruleset and generate target/pmd.xml.
pmd-bugs:
	$(MVN) pmd:pmd -Dpmd.rulesets=.pmd/bug-ruleset.xml

# Run both bug-finding static analyzers and generate reports in target/.
static-analysis:
	$(MAKE) spotbugs
	$(MAKE) pmd-bugs

# Run unit tests, excluding suites tagged with `@Tag("integration")`.
run-unit-tests:
	$(MVN) -DexcludedGroups=integration test

# Run integration tests.
run-integration-tests:
	$(MVN) -Dgroups=integration -DforkCount=1 -DreuseForks=true test

# Run both unit tests and integration tests.
test:
	$(MAKE) run-unit-tests
	$(MAKE) run-integration-tests

# Run unit tests and generate a JaCoCo coverage report.
# See: https://github.com/jacoco/jacoco
unit-coverage:
	$(MVN) -DexcludedGroups=integration clean jacoco:prepare-agent test \
		jacoco:report

# Run all tests and generate a JaCoCo coverage report.
# See: https://github.com/jacoco/jacoco
coverage:
	$(MVN) clean jacoco:prepare-agent test jacoco:report

# Start the service in the production environment.
start:
	$(MVN) spring-boot:start

# Stop the service in the production environment.
stop:
	$(MVN) spring-boot:stop

# Run the service in the test environment. This drops and recreates the test
# database. The database URL is defined in
# `src/main/resources/database-test.properties`. The password should be placed
# in `~/.pgpass`.
run-test:
	$(MVN) spring-boot:run -Dspring-boot.run.profiles=test

# Download source files.
download-sources:
	$(MVN) dependency:sources

# Clean build artifacts.
clean:
	rm -rf target

# Run a stress test case using K6. Please make sure that the API key exists in
# the database. It should exist if the test random seed is 471 (default value).
run-stress-test: src/test/js/stress.js
	tomorrow=$$(date -d tomorrow +%F 2>/dev/null || date -v+1d +%F) && \
	BASE_URL='http://localhost:8080' \
	API_KEY='9JenCwWSxS4JlVF3lGMXAfqe3ykVoTMPbVpm' \
	SEARCH_DATE="$$tomorrow" \
	k6 run $<
