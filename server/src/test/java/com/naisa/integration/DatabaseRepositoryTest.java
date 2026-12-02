package com.naisa.integration;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.model.entity.Client;
import com.naisa.model.entity.CrowdReport;
import com.naisa.model.entity.Review;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.CrowdReportRepository;
import com.naisa.repository.OpeningIntervalRepository;
import com.naisa.repository.ReviewRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Resources.WithId;

import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the repository queries and review schema against the migrated PostgreSQL database.
 *
 * @author Vincent Lai, Codex
 */
@Order(1100)
@Transactional
@Sql("repository-fixture.sql")
class DatabaseRepositoryTest extends IntegrationTest {
    @Autowired
    private ClientRepository clients;
    @Autowired
    private VenueRepository venues;
    @Autowired
    private SportRepository sports;
    @Autowired
    private VenueSportRepository offerings;
    @Autowired
    private OpeningIntervalRepository intervals;
    @Autowired
    private ReviewRepository reviews;
    @Autowired
    private CrowdReportRepository reports;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DataSource dataSource;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "00000000-0000-0000-0000-000000000099")
    void insertsAndRetrievesClientByKey(final String requestedKey) {
        final Client client = clients.insertClient(requestedKey);
        final String key = client.getApiKey();
        assertThat(UUID.fromString(key).toString()).isEqualTo(key);
        if (requestedKey != null) {
            assertThat(key).isEqualTo(requestedKey);
        }
        assertThat(client.getId()).isPositive();
        assertThat(clients.findClientByApiKey(key).getId()).isEqualTo(client.getId());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "unknown")
    void missingApiKeyHasNoClient(final String key) {
        assertThat(clients.findClientByApiKey(key)).isNull();
    }

    @Test
    void rejectsDuplicateApiKey() {
        final String key = clients.insertClient(null).getApiKey();
        assertThrows(DataIntegrityViolationException.class, () -> clients.insertClient(key));
    }

    @ParameterizedTest
    @CsvSource({ "-1, true", "-3, true", "-99, false" })
    void findsRegisteredVenueAndSport(final long id, final boolean present) {
        assertThat(venues.findByIdForUpdate(id).map(Venue::getId)).isEqualTo(
            present ? Optional.of(id) : Optional.empty()
        );
        assertThat(sports.existsById(id)).isEqualTo(present);
    }

    @Test
    void holdsVenueLockUntilTransactionEnds() throws SQLException {
        // The second connection can only see committed rows from the startup seed.
        final long id = jdbc.queryForObject("SELECT min(id) FROM venues WHERE id > 0", Long.class);
        assertThat(venues.findByIdForUpdate(id)).isPresent();
        try (Connection other = dataSource.getConnection();
            PreparedStatement lock = other.prepareStatement(
                "SELECT id FROM venues WHERE id = ? FOR UPDATE NOWAIT"
            )) {
            lock.setLong(1, id);
            assertThat(assertThrows(SQLException.class, lock::executeQuery).getSQLState())
                .isEqualTo("55P03");
            TestTransaction.end();
            try (ResultSet rows = lock.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(id);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({ "-1, '-11 -12'", "-2, -21", "-3, ''", "-99, ''" })
    void listsOfferingsWithTheirSportsForOneVenue(final long venueId, final String expected) {
        final List<VenueSport> rows = offerings.findByVenueId(venueId);
        assertIds(rows, expected);
        assertThat(rows).allSatisfy(
            row -> assertThat(Hibernate.isInitialized(row.getSport())).isTrue()
        );
    }

    @ParameterizedTest
    @CsvSource({ "'', ''", "-1, '-11 -12'", "-2, -21", "-3, ''", "-99, ''",
            "'-1 -2', '-11 -12 -21'", "'-1 -1 -99', '-11 -12'", "'-3 -99', ''" })
    void listsHoursForSelectedVenues(final String selected, final String expected) {
        final List<Long> venueIds = ids(selected);
        assertIds(intervals.findByVenueIdIn(venueIds), expected);
        if (venueIds.size() == 1) {
            assertIds(intervals.findByVenueId(venueIds.getFirst()), expected);
        }
    }

    @ParameterizedTest
    @CsvSource({ "-1, -1, -11", "-1, -2, -12", "-2, -2,", "-99, -1,", "-1, -99," })
    void findsOneOffering(final long venue, final long sport, final Long expected) {
        assertThat(offerings.findByVenueIdAndSportId(venue, sport).map(VenueSport::getId))
            .isEqualTo(Optional.ofNullable(expected));
    }

    @ParameterizedTest
    @CsvSource({ "-1, '-11 -21'", "-2, -12", "-3, ''", "-99, ''" })
    void listsAllOfferingsForOneSport(final long sport, final String expected) {
        assertOfferings(offerings.findBySportId(sport), expected);
    }

    @ParameterizedTest
    @CsvSource({ "-1, 0, -11", "-1, 12.49, -11", "-1, 12.50, '-11 -21'", "-1, 12.51, '-11 -21'",
            "-2, 14.99, ''", "-2, 15, -12", "-99, 100, ''" })
    void filtersOfferingsBySportAndInclusiveBudget(
        final long sport,
        final BigDecimal budget,
        final String expected
    ) {
        assertOfferings(offerings.findBySportIdAndPriceLessThanEqual(sport, budget), expected);
    }

    @ParameterizedTest
    @CsvSource({ "-1, alice, -1, , -1", "-1, alice, -1, -1, -2", "-2, alice, -1, , -3",
            "-1, bob, -1, , -4", "-1, alice, -2, , -5", "-1, alice, -1, -2,", "-2, bob, -1, ,",
            "-1, alice, -3, ," })
    void findsOnlyTheExactReviewScope(
        final long client,
        final String user,
        final long venue,
        final Long sport,
        final Long expected
    ) {
        assertThat(reviews.findExistingReview(client, user, venue, sport).map(Review::getId))
            .isEqualTo(Optional.ofNullable(expected));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = -1)
    void rejectsDuplicateReviewInTheSameScope(final Long sport) {
        assertThrows(
            DataIntegrityViolationException.class,
            () -> jdbc.update(
                "INSERT INTO reviews (client_id, external_user_id, venue_id, sport_id, rating) "
                    + "VALUES (-1, 'alice', -1, ?, 3)",
                sport
            )
        );
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
        venues            | -1  | latitude = 90.01          | 23514
        venues            | -1  | longitude = -180.01       | 23514
        venue_sports      | -11 | price = -0.01             | 23514
        venue_sports      | -12 | sport_id = -1             | 23505
        opening_intervals | -11 | day_of_week = 'FUNDAY'    | 23514
        reviews           | -1  | rating = 0                | 23514
        reviews           | -1  | rating = 6                | 23514
        reviews           | -2  | venue_id = -3             | 23503
        crowd_reports     | -10 | crowd_level = 'UNKNOWN'   | 23514
        """)
    void rejectsInvalidStoredValues(
        final String table,
        final long id,
        final String assignment,
        final String sqlState
    ) {
        final String update = "UPDATE " + table + " SET " + assignment + " WHERE id = ?";
        final DataIntegrityViolationException failure = assertThrows(
            DataIntegrityViolationException.class,
            () -> jdbc.update(update, id)
        );
        assertThat(failure.getMostSpecificCause()).isInstanceOfSatisfying(
            SQLException.class,
            cause -> assertThat(cause.getSQLState()).isEqualTo(sqlState)
        );
    }

    @Test
    void updatingReviewRefreshesOnlyItsUpdateTimestamp() {
        final Review review = reviews.findById(-1L).orElseThrow();
        final Instant created = review.getCreatedAt();
        final Instant previousUpdate = review.getUpdatedAt();
        review.setRating((short) 4);
        final Review updated = reviews.saveAndFlush(review);
        assertThat(updated.getCreatedAt()).isEqualTo(created);
        assertThat(updated.getUpdatedAt()).isAfter(previousUpdate);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void postingAReviewTwiceUpdatesTheOriginalRow(final boolean sportSpecific) throws Exception {
        final VenueSport offering = offerings.findByVenueId(1L).getFirst();
        final long venueId = offering.getVenue().getId();
        final String apiKey = clients.findById(-1L).orElseThrow().getApiKey();
        final ObjectNode body = jsonMapper.createObjectNode().put(
            "externalUserID",
            "returning-user"
        );
        if (sportSpecific) {
            body.put("sportId", offering.getSport().getId().longValue());
        }
        final long first = postReview(
            venueId,
            apiKey,
            body.put("rating", 1).put("comment", "First")
        );
        final long second = postReview(
            venueId,
            apiKey,
            body.put("rating", 5).put("comment", "Revised")
        );
        assertThat(second).isEqualTo(first).isPositive();
        assertThat(
            jdbc.queryForMap(
                "SELECT rating::integer, comment_content, sport_id FROM reviews WHERE id = ?",
                first
            )
        ).containsEntry("rating", 5).containsEntry("comment_content", "Revised").containsEntry(
            "sport_id",
            sportSpecific ? offering.getSport().getId() : null
        );
    }

    private long postReview(final long venueId, final String key, final ObjectNode body)
        throws Exception {
        final String response = mvc.perform(
            post("/v1/venues/{venueId}/reviews", venueId).header("Authorization", "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON).content(
                    jsonMapper.writeValueAsString(body)
                )
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(response).get("data").get("id").asLong();
    }

    @ParameterizedTest
    @CsvSource({ "-1, , 0, '-5 -8 -9'", "-1, -1, 0, '-5 -6 -9'", "-1, -2, 0, '-4 -5 -9'",
            "-1, -1, 120, '-5 -6'", "-1, -1, 121, ''", "-2, , 0, -3", "-3, , 0, ''" })
    void returnsEachReportersLatestEligibleReportInOrder(
        final long venue,
        final Long sport,
        final int cutoffSeconds,
        final String expected
    ) {
        final Instant cutoff = Instant.parse("2025-01-01T00:00:00Z").plusSeconds(cutoffSeconds);
        assertThat(reports.findLatestReports(venue, sport, cutoff)).extracting(CrowdReport::getId)
            .containsExactlyElementsOf(ids(expected));
    }

    private static void assertIds(final List<? extends WithId> rows, final String expected) {
        assertThat(rows).extracting(WithId::getId).containsExactlyInAnyOrderElementsOf(
            ids(expected)
        );
    }

    private static void assertOfferings(final List<VenueSport> rows, final String expected) {
        assertIds(rows, expected);
        assertThat(rows).allSatisfy(row -> {
            assertThat(Hibernate.isInitialized(row.getVenue())).isTrue();
            assertThat(Hibernate.isInitialized(row.getSport())).isTrue();
        });
    }

    private static List<Long> ids(final String value) {
        return value.isEmpty() ? List.of()
            : Arrays.stream(value.split(" ")).map(Long::valueOf).toList();
    }
}
