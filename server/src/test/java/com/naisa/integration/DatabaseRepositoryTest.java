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
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.model.entity.Client;
import com.naisa.model.entity.CrowdReport;
import com.naisa.model.entity.Review;
import com.naisa.model.entity.VenueSport;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.CrowdReportRepository;
import com.naisa.repository.OpeningIntervalRepository;
import com.naisa.repository.ReviewRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Resources.WithId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Exercises the repository queries and review schema against the migrated PostgreSQL database.
 *
 * @author Vincent Lai, Codex, Vincent Lai, Gemini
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
    @ValueSource(strings = "0123456789abcdefghijklmnopqrstuvwxyz")
    void insertsAndRetrievesClientByKey(final String requestedKey) {
        final Client client = clients.insertClient(requestedKey);
        final String key = client.getApiKey();
        if (requestedKey == null) {
            assertThat(UUID.fromString(key).toString()).isEqualTo(key);
        } else {
            assertThat(key).isEqualTo(requestedKey);
        }
        assertThat(client.getId()).isPositive();
        assertThat(clients.findClientByApiKey(key).getId()).isEqualTo(client.getId());
    }

    @Test
    void rejectsDuplicateApiKey() {
        final String key = clients.insertClient(null).getApiKey();
        assertThrows(DataIntegrityViolationException.class, () -> clients.insertClient(key));
    }

    @Test
    void lockingAMissingVenueReturnsEmpty() {
        assertThat(venues.findByIdForUpdate(-99L)).isEmpty();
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
    @CsvSource({ "-1, '-11 -12'", "-3, ''" })
    void listsOfferingsWithTheirSportsForOneVenue(final long venueId, final String expected) {
        final List<VenueSport> rows = offerings.findByVenueId(venueId);
        assertIds(rows, expected);
        assertThat(rows).allSatisfy(
            row -> assertThat(Hibernate.isInitialized(row.getSport())).isTrue()
        );
    }

    @Test
    void listsSplitOpeningHoursForOneVenue() {
        assertIds(intervals.findByVenueId(-1L), "-11 -12");
    }

    @ParameterizedTest
    @CsvSource({ "'', ''", "'-1 -2', '-11 -12 -21'", "'-1 -1 -99', '-11 -12'" })
    void listsHoursForSelectedVenues(final String selected, final String expected) {
        assertIds(intervals.findByVenueIdIn(ids(selected)), expected);
    }

    @ParameterizedTest
    @CsvSource({ "-1, -2, -12", "-2, -1, -21", "-2, -2," })
    void findsOneOffering(final long venue, final long sport, final Long expected) {
        assertThat(offerings.findByVenueIdAndSportId(venue, sport).map(VenueSport::getId))
            .isEqualTo(Optional.ofNullable(expected));
    }

    @ParameterizedTest
    @CsvSource({ "-1, '-11 -21'", "-3, ''" })
    void listsAllOfferingsForOneSport(final long sport, final String expected) {
        assertOfferings(offerings.findBySportId(sport), expected);
    }

    @ParameterizedTest
    @CsvSource({ "-1, 0, -11", "-1, 12.49, -11", "-1, 12.50, '-11 -21'", "-2, 14.99, ''",
            "-2, 15, -12" })
    void filtersOfferingsBySportAndInclusiveBudget(
        final long sport,
        final BigDecimal budget,
        final String expected
    ) {
        assertOfferings(offerings.findBySportIdAndPriceLessThanEqual(sport, budget), expected);
    }

    @ParameterizedTest
    @CsvSource({ "-1, alice, -1, , -1", "-2, alice, -1, , -3", "-1, bob, -1, , -4",
            "-1, alice, -1, -1, -2", "-1, alice, -1, -2," })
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

    /**
     * Verifies that invalid column values and foreign keys violate database constraints.
     *
     * @author Vincent Lai, Codex, Vincent Lai, Gemini
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
        venues            | -1  | latitude = -90.01          | 23514
        venues            | -1  | latitude = 90.01           | 23514
        venues            | -1  | longitude = -180.01        | 23514
        venues            | -1  | longitude = 180.01         | 23514
        venues            | -1  | created_by_client_id = -99 | 23503
        venue_sports      | -11 | price = -0.01              | 23514
        venue_sports      | -12 | sport_id = -1              | 23505
        opening_intervals | -11 | day_of_week = 'FUNDAY'     | 23514
        reviews           | -1  | rating = 0                 | 23514
        reviews           | -1  | rating = 6                 | 23514
        reviews           | -2  | venue_id = -3              | 23503
        reviews           | -4  | external_user_id = 'alice' | 23505
        reviews           | -1  | sport_id = -1              | 23505
        crowd_reports     | -10 | crowd_level = 'UNKNOWN'    | 23514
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

    /**
     * Verifies that valid schema boundary values are accepted across venue, offering, and review
     * tables.
     *
     * @author Vincent Lai, Gemini
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
        venues       | -1  | latitude = -90.0
        venues       | -1  | latitude = 90.0
        venues       | -1  | longitude = -180.0
        venues       | -1  | longitude = 180.0
        venue_sports | -11 | price = 0.00
        venue_sports | -11 | has_lighting = true
        venue_sports | -11 | has_lighting = false
        venue_sports | -11 | has_lighting = NULL
        reviews      | -1  | rating = 1
        reviews      | -1  | rating = 5
        """)
    void acceptsValidSchemaBoundaries(final String table, final long id, final String assignment) {
        assertThat(jdbc.update("UPDATE " + table + " SET " + assignment + " WHERE id = ?", id))
            .isEqualTo(1);
    }

    /**
     * Verifies review ordering by descending update time then descending ID, with sport loading.
     *
     * @author Vincent Lai, Gemini
     */
    @Test
    void listsVenueReviewsByUpdatedAtDescThenIdDesc() {
        final List<Review> initial = reviews.findByVenueIdOrderByUpdatedAtDescIdDesc(-1L);
        assertThat(initial).extracting(Review::getId).containsExactly(-1L, -2L, -3L, -4L);
        assertThat(Hibernate.isInitialized(initial.get(1).getSport())).isTrue();

        final Review revised = reviews.findById(-4L).orElseThrow();
        revised.setRating((short) 5);
        reviews.saveAndFlush(revised);

        assertThat(reviews.findByVenueIdOrderByUpdatedAtDescIdDesc(-1L)).extracting(Review::getId)
            .containsExactly(-4L, -1L, -2L, -3L);
        assertThat(reviews.findByVenueIdOrderByUpdatedAtDescIdDesc(-3L)).isEmpty();
    }

    /**
     * Verifies that deleting a venue-sport offering cascades to sport-specific reviews while
     * keeping whole-venue reviews intact.
     *
     * @author Vincent Lai, Gemini
     */
    @Test
    void deletingVenueSportCascadesToSportSpecificReviewsOnly() {
        jdbc.update("DELETE FROM venue_sports WHERE id = -11");

        assertThat(reviews.findById(-2L)).isEmpty();
        assertThat(reviews.findById(-1L)).isPresent();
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
    @CsvSource({ "-1, , 0, '-5 -8 -9'", "-1, -1, 0, '-5 -6 -9'", "-1, -2, 0, '-4 -5 -9'",
            "-1, -1, 120, '-5 -6'", "-1, -1, 121, ''", "-2, , 0, -3" })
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
