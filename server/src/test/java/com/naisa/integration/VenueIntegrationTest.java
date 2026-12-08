package com.naisa.integration;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.naisa.common.Capsule;
import com.naisa.constant.VenueConstant;
import com.naisa.model.vo.AlternativeVenueResponse;
import com.naisa.model.vo.CompareVenuesResponse;
import com.naisa.model.vo.VenueComparisonResponse;
import com.naisa.model.vo.VenueResponse;
import com.naisa.model.vo.VenueSearchResultResponse;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests venue API endpoints and the venue data available after startup.
 *
 * @author James Chen, Codex, Vincent Lai, Codex, Vincent Lai, Gemini, Andrew Hsu, Codex
 */
@Order(1000)
@Transactional
class VenueIntegrationTest extends IntegrationTest {
    private static final String VENUES = "/v1/venues";
    private static final String ALTERNATIVES = "/v1/venues/alternatives";
    private static final double COURT_LATITUDE = 30.0;
    private static final double COURT_LONGITUDE = -30.0;
    private static final long SPORT_ID = 1L;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void comparesTwoSeededVenuesOfferingTheSameSport() throws Exception {
        final String path = "/v1/venues/comparison?venueIds=1,2&sportId=1"
            + "&latitude=40.81&longitude=-73.96";
        final MvcResponse<CompareVenuesResponse> response = sendRequest(
            new Route(HttpMethod.GET, path),
            CompareVenuesResponse.class
        );

        assertEquals(
            HttpStatus.OK.value(),
            response.mvcResult().getResponse().getStatus(),
            response.capsule()::getMessage
        );
        assertThat(response.capsule().getData().getVenueComparisonResponses()).extracting(
            VenueComparisonResponse::getVenueId
        ).containsExactlyInAnyOrder(1L, 2L);
    }

    @ParameterizedTest
    @CsvSource({ "opening_intervals, day_of_week", "reviews, id", "crowd_reports, id" })
    void startupSeedsMultipleRelatedRecordsAtAVenue(final String table, final String column) {
        final String sql = """
            SELECT EXISTS (SELECT 1 FROM %s GROUP BY venue_id HAVING count(DISTINCT %s) > 1)
            """.formatted(table, column);
        assertThat(jdbc.queryForObject(sql, Boolean.class)).as("multiple %s at a venue", table)
            .isTrue();
    }

    /**
     * Verifies that a venue search returns an empty list when no venues lie within the radius.
     *
     * @author James Chen, Codex
     */
    @Test
    void searchReturnsEmptyListWhenNoVenuesAreNearby() throws Exception {
        final LocalDate tomorrow = LocalDate.now(ZoneId.of(VenueConstant.REQUEST_TIMEZONE))
            .plusDays(1);
        // The test database seeds venues in New York City.
        final String path = "/v1/venues?coordinates[0].latitude=0&coordinates[0].longitude=0"
            + "&sportId=1&time=12:00&maxDistance=1&budget=100&date=" + tomorrow;
        final MvcResponse<VenueSearchResultResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, path),
            VenueSearchResultResponse[].class
        );

        assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
        final Capsule<VenueSearchResultResponse[]> capsule = response.capsule();
        assertNull(capsule.getErrorCode());
        assertEquals("No venues match the search parameters.", capsule.getMessage());
        assertArrayEquals(new VenueSearchResultResponse[0], capsule.getData());
    }

    /**
     * Checks the returned venue, member distances, and exact radius and budget limits.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 9, 10 })
    void searchAcceptsSupportedGroupSizes(final int members) throws Exception {
        final LocalDate date = tomorrow();
        final long venueId = insertVenue(date);

        final MvcResponse<VenueSearchResultResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, searchQuery(VENUES, date, members).build().toUriString()),
            VenueSearchResultResponse[].class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.capsule().getData()).singleElement().satisfies(venue -> {
            assertThat(venue.getVenueId()).isEqualTo(venueId);
            assertThat(venue.getMemberDistancesKm()).hasSize(members).containsOnly(0.0);
            assertThat(venue.getHourlyPrice()).isEqualByComparingTo("25.00");
            assertThat(venue.getIsIndoor()).isTrue();
            assertThat(venue.getHasLighting()).isTrue();
        });
    }

    /**
     * Checks when the opening interval starts and ends and when the price exceeds the budget.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @CsvSource({ "11:59, 25, 0", "12:00, 25, 1", "15:59, 25, 1", "16:00, 25, 0", "16:01, 25, 0",
            "14:00, 24.99, 0", "14:00, 25.01, 1", "14:00, , 0", "14:00, 0, 0", "14:00, 0.01, 0" })
    void searchAppliesOpeningHoursAndBudget(final String time, final String budget, final int size)
        throws Exception {
        final LocalDate date = tomorrow();
        insertVenue(date);
        final String path = searchQuery(VENUES, date, 1).replaceQueryParam("time", time)
            .replaceQueryParam("budget").queryParamIfPresent("budget", Optional.ofNullable(budget))
            .replaceQueryParam("maxDistance", 0.01).build().toUriString();

        final MvcResponse<VenueSearchResultResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, path),
            VenueSearchResultResponse[].class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.capsule().getData()).hasSize(size);
    }

    /**
     * Checks coordinate limits on a valid query.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @CsvSource({ "-90, -180", "90, 180", "-89.9, -179.9", "89.9, 179.9" })
    void searchAcceptsCoordinateLimits(final String latitude, final String longitude)
        throws Exception {
        final String path = searchQuery(VENUES, tomorrow(), 1).replaceQueryParam(
            "coordinates[0].latitude",
            latitude
        ).replaceQueryParam("coordinates[0].longitude", longitude).build().toUriString();

        final MvcResponse<VenueSearchResultResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, path),
            VenueSearchResultResponse[].class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.capsule().getData()).isEmpty();
    }

    /**
     * Exercises the same request-field validation through both search routes.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({ "coordinates[0].latitude, -90.1", "coordinates[0].latitude, 90.1",
            "coordinates[0].latitude, north", "coordinates[0].latitude,",
            "coordinates[0].longitude, -180.1", "coordinates[0].longitude, 180.1",
            "coordinates[0].longitude, west", "coordinates[0].longitude,", "sportId,", "sportId, 0",
            "sportId, -1", "sportId, tennis", "date,", "date, 2027-13-01", "date, tomorrow",
            "time,", "time, 24:01", "time, noon", "maxDistance,", "maxDistance, -0.01",
            "maxDistance, far", "budget, -0.01", "budget, free" })
    void bothSearchRoutesValidateSharedFields(final String field, final String value)
        throws Exception {
        for (final String endpoint : new String[] { VENUES, ALTERNATIVES }) {
            final UriComponentsBuilder query = searchQuery(endpoint, tomorrow(), 1)
                .replaceQueryParam(field).queryParamIfPresent(field, Optional.ofNullable(value));
            assertError(
                query.build().toUriString(),
                HttpStatus.BAD_REQUEST,
                "request.validation_failed"
            );
        }
    }

    /**
     * Checks the rejected sizes below and above the supported group-size range.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @ValueSource(ints = { 0, 11 })
    void bothSearchRoutesRejectUnsupportedGroupSizes(final int members) throws Exception {
        for (final String endpoint : new String[] { VENUES, ALTERNATIVES }) {
            assertError(
                searchQuery(endpoint, tomorrow(), members).build().toUriString(),
                HttpStatus.BAD_REQUEST,
                "request.validation_failed"
            );
        }
    }

    /**
     * Matches a venue after an allowed time change and preserves the other search values.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @ValueSource(strings = { "TIME", "TIME,MAX_DISTANCE" })
    void alternativesFindsVenueWithOnlyATimeChange(final String allowedChanges) throws Exception {
        final LocalDate date = tomorrow();
        final long venueId = insertVenue(date);
        final String path = searchQuery(ALTERNATIVES, date, 1).replaceQueryParam("time", "11:00")
            .replaceQueryParam("allowedChanges", allowedChanges).build().toUriString();

        final MvcResponse<AlternativeVenueResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, path),
            AlternativeVenueResponse[].class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.capsule().getData()).isNotEmpty();
        final AlternativeVenueResponse first = response.capsule().getData()[0];
        assertThat(first.getVenueSearchResult().getVenueId()).isEqualTo(venueId);
        assertThat(first.getDate()).isEqualTo(date);
        assertThat(first.getTime()).isEqualTo(LocalTime.NOON);
        assertThat(first.getDateTimeDifferenceInMinutes()).isEqualTo(60);
        assertThat(first.getNumChangedConstraint()).isEqualTo(1);
        assertThat(first.getMaxDistance()).isZero();
        assertThat(first.getBudget()).isEqualByComparingTo("25.00");
    }

    /**
     * Rejects missing, empty, and unrecognized permissions to change the search.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "time", "TIME,PRICE" })
    void alternativesRejectsInvalidAllowedChanges(final String changes) throws Exception {
        final UriComponentsBuilder query = searchQuery(ALTERNATIVES, tomorrow(), 1)
            .replaceQueryParam("allowedChanges").queryParamIfPresent(
                "allowedChanges",
                Optional.ofNullable(changes)
            );

        assertError(
            query.build().toUriString(),
            HttpStatus.BAD_REQUEST,
            "request.validation_failed"
        );
    }

    /**
     * Checks domain errors after both search routes bind a valid query.
     *
     * @author Andrew Hsu, Codex
     */
    @Test
    void bothSearchRoutesRejectUnknownSportsAndPastDates() throws Exception {
        for (final String endpoint : new String[] { VENUES, ALTERNATIVES }) {
            final String unknownSport = searchQuery(endpoint, tomorrow(), 1).replaceQueryParam(
                "sportId",
                Long.MAX_VALUE
            ).build().toUriString();
            assertError(unknownSport, HttpStatus.NOT_FOUND, "sport.not_found");

            final String past = searchQuery(endpoint, tomorrow().minusDays(2), 1).build()
                .toUriString();
            assertError(past, HttpStatus.BAD_REQUEST, "request.validation_failed");
        }
    }

    /**
     * Distinguishes no nearby offerings from an offering that is closed.
     *
     * @author Andrew Hsu, Codex
     */
    @Test
    void alternativesDistinguishesNoOfferingsFromClosedVenues() throws Exception {
        final LocalDate date = tomorrow();
        final String path = searchQuery(ALTERNATIVES, date, 1).replaceQueryParam("time", "08:00")
            .build().toUriString();
        assertError(path, HttpStatus.NOT_FOUND, "venue.no_nearby_venues");

        insertVenue(date);
        final MvcResponse<AlternativeVenueResponse[]> response = sendRequest(
            new Route(HttpMethod.GET, path),
            AlternativeVenueResponse[].class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.capsule().getData()).isEmpty();
    }

    /**
     * Checks the retrieval response before and after related records are stored.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void venueDetailsIncludesAvailableSportsAndHours(final boolean hasDetails) throws Exception {
        final LocalDate date = tomorrow();
        final long venueId = insertVenue(hasDetails ? date : null);
        final MvcResponse<VenueResponse> response = sendRequest(
            new Route(HttpMethod.GET, VENUES + "/" + venueId),
            VenueResponse.class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        final VenueResponse venue = response.capsule().getData();
        assertThat(venue.getVenueId()).isEqualTo(venueId);
        assertThat(venue.getName()).isEqualTo("API Test Court");
        if (hasDetails) {
            assertThat(venue.getSports()).singleElement().satisfies(sport -> {
                assertThat(sport.getSportId()).isEqualTo(SPORT_ID);
                assertThat(sport.getHourlyPrice()).isEqualByComparingTo("25.00");
            });
            assertThat(venue.getOpeningIntervals()).singleElement().satisfies(interval -> {
                assertThat(interval.getDayOfWeek()).isEqualTo(date.getDayOfWeek());
                assertThat(interval.getOpensAt()).isEqualTo(LocalTime.NOON);
            });
        } else {
            assertThat(venue.getSports()).isEmpty();
            assertThat(venue.getOpeningIntervals()).isEmpty();
        }
    }

    /**
     * Distinguishes an unknown numeric ID from an ID the controller cannot parse.
     *
     * @author Andrew Hsu, Codex
     */
    @ParameterizedTest
    @CsvSource({ "-1, NOT_FOUND, venue.not_found", "0, NOT_FOUND, venue.not_found",
            "9223372036854775807, NOT_FOUND, venue.not_found",
            "9223372036854775808, BAD_REQUEST, request.invalid_parameter",
            "court, BAD_REQUEST, request.invalid_parameter" })
    void venueDetailsRejectsUnknownOrMalformedIds(
        final String id,
        final HttpStatus status,
        final String code
    ) throws Exception {
        assertError(VENUES + "/" + id, status, code);
    }

    /**
     * Builds a valid, exact-radius test query for either search route. Keep the indexed parameter
     * names unencoded for the MockMvc request builder.
     *
     * @author Andrew Hsu, Codex
     */
    private static UriComponentsBuilder searchQuery(
        final String endpoint,
        final LocalDate date,
        final int members
    ) {
        final UriComponentsBuilder query = UriComponentsBuilder.fromPath(endpoint).queryParam(
            "sportId",
            SPORT_ID
        ).queryParam("date", date).queryParam("time", "14:00").queryParam("maxDistance", 0)
            .queryParam("budget", 25);
        for (int member = 0; member < members; member++) {
            query.queryParam("coordinates[" + member + "].latitude", COURT_LATITUDE);
            query.queryParam("coordinates[" + member + "].longitude", COURT_LONGITUDE);
        }
        if (ALTERNATIVES.equals(endpoint)) {
            query.queryParam("allowedChanges", "TIME");
        }
        return query;
    }

    /**
     * Checks both HTTP status and the API error code.
     *
     * @author Andrew Hsu, Codex
     */
    private void assertError(final String path, final HttpStatus status, final String code)
        throws Exception {
        final MvcResponse<Object> response = sendRequest(
            new Route(HttpMethod.GET, path),
            Object.class
        );

        assertThat(response.mvcResult().getResponse().getStatus()).as(path).isEqualTo(
            status.value()
        );
        assertThat(response.capsule().getErrorCode()).as(path).isEqualTo(code);
    }

    /**
     * Inserts a venue outside the seeded catalog area. The test transaction rolls back its rows.
     *
     * @author Andrew Hsu, Codex
     */
    private long insertVenue(final LocalDate openingDate) {
        final long venueId = jdbc.queryForObject("""
            INSERT INTO venues (name, address, latitude, longitude, timezone)
            VALUES ('API Test Court', '1 Test Way', ?, ?, ?) RETURNING id
            """, Long.class, COURT_LATITUDE, COURT_LONGITUDE, VenueConstant.REQUEST_TIMEZONE);
        if (openingDate != null) {
            jdbc.update("""
                INSERT INTO venue_sports (venue_id, sport_id, price, is_indoor, has_lighting)
                VALUES (?, ?, 25, true, true)
                """, venueId, SPORT_ID);
            jdbc.update("""
                INSERT INTO opening_intervals (venue_id, day_of_week, opens_at, closes_at)
                VALUES (?, ?, '12:00', '16:00')
                """, venueId, openingDate.getDayOfWeek().name());
        }
        return venueId;
    }

    /**
     * Selects a future test date in the same time zone as the API.
     *
     * @author Andrew Hsu, Codex
     */
    private static LocalDate tomorrow() {
        return LocalDate.now(ZoneId.of(VenueConstant.REQUEST_TIMEZONE)).plusDays(1);
    }
}
