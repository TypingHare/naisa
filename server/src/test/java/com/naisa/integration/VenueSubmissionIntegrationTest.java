package com.naisa.integration;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.model.entity.Client;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Integration tests for venue creation and review submission/listing endpoints (Operations 8 and
 * 9).
 *
 * @author Vincent Lai, Gemini
 */
@Order(1200)
@Transactional
class VenueSubmissionIntegrationTest extends IntegrationTest {
    @Autowired
    private ClientRepository clientRepository;
    @Autowired
    private SportRepository sportRepository;
    @Autowired
    private VenueRepository venueRepository;
    @Autowired
    private VenueSportRepository venueSportRepository;
    @Autowired
    private JdbcTemplate jdbc;

    private Client clientA;
    private Client clientB;
    private String apiKeyA;
    private String apiKeyB;
    private Venue venue;
    private Sport offeredSport;
    private Sport otherSport;

    @BeforeEach
    void setUpFixtures() {
        final List<Client> clients = clientRepository.findAll(Sort.by("id"));
        clientA = clients.get(0);
        clientB = clients.get(1);
        apiKeyA = clientA.getApiKey();
        apiKeyB = clientB.getApiKey();

        final List<Sport> sports = sportRepository.findAll(Sort.by("id"));
        offeredSport = sports.get(0);
        otherSport = sports.get(1);

        venue = createTestVenue("Submission Test Court");
        venueSportRepository.saveAndFlush(Beans.create(VenueSport.class, it -> {
            it.setVenue(venue);
            it.setSport(offeredSport);
            it.setPrice(new BigDecimal("15.00"));
            it.setIsIndoor(true);
            it.setHasLighting(true);
        }));
    }

    private Venue createTestVenue(final String name) {
        return venueRepository.saveAndFlush(Beans.create(Venue.class, it -> {
            it.setName(name);
            it.setAddress("100 Test Way, New York, NY");
            it.setLatitude(40.81);
            it.setLongitude(-73.96);
            it.setTimezone("America/New_York");
            it.setCreatedByClient(clientA);
        }));
    }

    private ObjectNode validVenuePayload() {
        return jsonMapper.createObjectNode().put("name", "Riverside Court").put(
            "address",
            "1 Riverside Drive, New York, NY"
        ).put("latitude", 40.812345).put("longitude", -73.961234).put(
            "timezone",
            "America/New_York"
        );
    }

    private ObjectNode validReviewPayload() {
        return jsonMapper.createObjectNode().put("externalUserID", "member-1").put("rating", 5).put(
            "comment",
            "Great court."
        );
    }

    private MvcResult sendJson(
        final HttpMethod method,
        final String path,
        final String apiKey,
        final String body
    ) throws Exception {
        return mvc.perform(
            MockMvcRequestBuilders.request(method, path).header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON).content(body)
        ).andReturn();
    }

    private MvcResult sendGet(final String path, final String apiKey) throws Exception {
        return mvc.perform(
            MockMvcRequestBuilders.get(path).header("Authorization", "Bearer " + apiKey)
        ).andReturn();
    }

    private JsonNode parseBody(final MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private long postVenue(final String apiKey, final ObjectNode payload) throws Exception {
        final MvcResult result = sendJson(
            HttpMethod.POST,
            "/v1/venues",
            apiKey,
            jsonMapper.writeValueAsString(payload)
        );
        assertEquals(HttpStatus.CREATED.value(), result.getResponse().getStatus());
        final JsonNode body = parseBody(result);
        assertEquals("Venue created.", body.path("message").asString());
        assertNull(body.get("errorCode"));
        final long id = body.path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    private long postReview(final long targetVenueId, final String apiKey, final ObjectNode payload)
        throws Exception {
        final MvcResult result = sendJson(
            HttpMethod.POST,
            "/v1/venues/" + targetVenueId + "/reviews",
            apiKey,
            jsonMapper.writeValueAsString(payload)
        );
        assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
        final JsonNode body = parseBody(result);
        assertEquals("Review saved.", body.path("message").asString());
        assertNull(body.get("errorCode"));
        final long id = body.path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    private void assertError(
        final MvcResult result,
        final int expectedStatus,
        final String expectedErrorCode
    ) throws Exception {
        assertEquals(expectedStatus, result.getResponse().getStatus());
        final JsonNode body = parseBody(result);
        assertEquals(expectedErrorCode, body.path("errorCode").asString());
        assertNull(body.get("data"));
        assertThat(body.path("message").asString()).isNotBlank();
    }

    private long countRows(final String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    /** Tests for {@code POST /v1/venues}. */
    @Nested
    @DisplayName("POST /v1/venues")
    class AddVenue {
        @Test
        @DisplayName("creates normalized venue attributed to authenticated client and retrievable")
        void createsVenueWithNormalizedFieldsAndClientAttribution() throws Exception {
            final ObjectNode payload = validVenuePayload().put("name", "  Riverside Court  ").put(
                "address",
                "  1 Riverside Drive  "
            ).put("timezone", "  America/New_York  ");

            final long createdId = postVenue(apiKeyA, payload);

            final Map<String, Object> row = jdbc.queryForMap("""
                SELECT name, address, latitude, longitude, timezone,
                       created_by_client_id, created_at
                FROM venues
                WHERE id = ?
                """, createdId);
            assertEquals("Riverside Court", row.get("name"));
            assertEquals("1 Riverside Drive", row.get("address"));
            assertEquals(40.812345, ((Number) row.get("latitude")).doubleValue(), 1e-9);
            assertEquals(-73.961234, ((Number) row.get("longitude")).doubleValue(), 1e-9);
            assertEquals("America/New_York", row.get("timezone"));
            assertEquals(clientA.getId(), ((Number) row.get("created_by_client_id")).longValue());
            assertNotNull(row.get("created_at"));

            final MvcResult getResult = sendGet("/v1/venues/" + createdId, apiKeyA);
            assertEquals(HttpStatus.OK.value(), getResult.getResponse().getStatus());
            final JsonNode data = parseBody(getResult).path("data");
            assertEquals(createdId, data.path("venueId").asLong());
            assertEquals("Riverside Court", data.path("name").asString());
            assertThat(data.path("sports")).isEmpty();
            assertThat(data.path("openingIntervals")).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("validVenueBoundaries")
        @DisplayName("accepts valid field boundaries")
        void acceptsValidBoundaries(final String label, final Consumer<ObjectNode> mutator)
            throws Exception {
            final ObjectNode payload = validVenuePayload();
            mutator.accept(payload);

            final long createdId = postVenue(apiKeyA, payload);
            final Map<String, Object> row = jdbc.queryForMap(
                "SELECT name, address, latitude, longitude, timezone FROM venues WHERE id = ?",
                createdId
            );
            assertEquals(payload.path("name").asString().strip(), row.get("name"));
            assertEquals(payload.path("address").asString().strip(), row.get("address"));
            assertEquals(
                payload.path("latitude").asDouble(),
                ((Number) row.get("latitude")).doubleValue(),
                1e-9
            );
            assertEquals(
                payload.path("longitude").asDouble(),
                ((Number) row.get("longitude")).doubleValue(),
                1e-9
            );
            assertEquals(payload.path("timezone").asString().strip(), row.get("timezone"));
        }

        static Stream<Arguments> validVenueBoundaries() {
            return Stream.of(
                Arguments.of("name length 1", (Consumer<ObjectNode>) it -> it.put("name", "A")),
                Arguments.of(
                    "name length 255",
                    (Consumer<ObjectNode>) it -> it.put("name", "N".repeat(255))
                ),
                Arguments.of(
                    "address length 1",
                    (Consumer<ObjectNode>) it -> it.put("address", "1")
                ),
                Arguments.of(
                    "address length 255",
                    (Consumer<ObjectNode>) it -> it.put("address", "S".repeat(255))
                ),
                Arguments.of(
                    "latitude -90",
                    (Consumer<ObjectNode>) it -> it.put("latitude", -90.0)
                ),
                Arguments.of("latitude 0", (Consumer<ObjectNode>) it -> it.put("latitude", 0.0)),
                Arguments.of("latitude 90", (Consumer<ObjectNode>) it -> it.put("latitude", 90.0)),
                Arguments.of(
                    "longitude -180",
                    (Consumer<ObjectNode>) it -> it.put("longitude", -180.0)
                ),
                Arguments.of("longitude 0", (Consumer<ObjectNode>) it -> it.put("longitude", 0.0)),
                Arguments.of(
                    "longitude 180",
                    (Consumer<ObjectNode>) it -> it.put("longitude", 180.0)
                ),
                Arguments.of("timezone UTC", (Consumer<ObjectNode>) it -> it.put("timezone", "UTC"))
            );
        }

        @Test
        @DisplayName("repeated payloads create distinct venues attributed to each client")
        void repeatedPayloadsCreateDistinctVenuesAttributedPerClient() throws Exception {
            final ObjectNode payload = validVenuePayload();
            final long firstId = postVenue(apiKeyA, payload);
            final long secondId = postVenue(apiKeyB, payload);

            assertNotEquals(firstId, secondId);
            assertEquals(
                clientA.getId(),
                jdbc.queryForObject(
                    "SELECT created_by_client_id FROM venues WHERE id = ?",
                    Long.class,
                    firstId
                )
            );
            assertEquals(
                clientB.getId(),
                jdbc.queryForObject(
                    "SELECT created_by_client_id FROM venues WHERE id = ?",
                    Long.class,
                    secondId
                )
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidVenuePayloads")
        @DisplayName("rejects invalid fields and unknown timezones without persisting")
        void rejectsInvalidVenueRequest(
            final String label,
            final Consumer<ObjectNode> mutator,
            final String expectedErrorCode
        ) throws Exception {
            final long beforeCount = countRows("venues");
            final ObjectNode payload = validVenuePayload();
            mutator.accept(payload);

            final MvcResult result = sendJson(
                HttpMethod.POST,
                "/v1/venues",
                apiKeyA,
                jsonMapper.writeValueAsString(payload)
            );

            assertError(result, HttpStatus.BAD_REQUEST.value(), expectedErrorCode);
            assertEquals(beforeCount, countRows("venues"));
        }

        static Stream<Arguments> invalidVenuePayloads() {
            return Stream.of(
                Arguments.of(
                    "missing name",
                    (Consumer<ObjectNode>) it -> it.remove("name"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null name",
                    (Consumer<ObjectNode>) it -> it.putNull("name"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "empty name",
                    (Consumer<ObjectNode>) it -> it.put("name", ""),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "blank name",
                    (Consumer<ObjectNode>) it -> it.put("name", "   "),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "name length 256",
                    (Consumer<ObjectNode>) it -> it.put("name", "N".repeat(256)),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing address",
                    (Consumer<ObjectNode>) it -> it.remove("address"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null address",
                    (Consumer<ObjectNode>) it -> it.putNull("address"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "empty address",
                    (Consumer<ObjectNode>) it -> it.put("address", ""),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "blank address",
                    (Consumer<ObjectNode>) it -> it.put("address", "   "),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "address length 256",
                    (Consumer<ObjectNode>) it -> it.put("address", "S".repeat(256)),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing latitude",
                    (Consumer<ObjectNode>) it -> it.remove("latitude"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null latitude",
                    (Consumer<ObjectNode>) it -> it.putNull("latitude"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "latitude below -90",
                    (Consumer<ObjectNode>) it -> it.put("latitude", -90.0001),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "latitude above 90",
                    (Consumer<ObjectNode>) it -> it.put("latitude", 90.0001),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing longitude",
                    (Consumer<ObjectNode>) it -> it.remove("longitude"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null longitude",
                    (Consumer<ObjectNode>) it -> it.putNull("longitude"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "longitude below -180",
                    (Consumer<ObjectNode>) it -> it.put("longitude", -180.0001),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "longitude above 180",
                    (Consumer<ObjectNode>) it -> it.put("longitude", 180.0001),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing timezone",
                    (Consumer<ObjectNode>) it -> it.remove("timezone"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null timezone",
                    (Consumer<ObjectNode>) it -> it.putNull("timezone"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "empty timezone",
                    (Consumer<ObjectNode>) it -> it.put("timezone", ""),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "blank timezone",
                    (Consumer<ObjectNode>) it -> it.put("timezone", "   "),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "timezone length 33",
                    (Consumer<ObjectNode>) it -> it.put("timezone", "Z".repeat(33)),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "unrecognized timezone",
                    (Consumer<ObjectNode>) it -> it.put("timezone", "Mars/Olympus"),
                    "venue.invalid_timezone"
                ),
                Arguments.of(
                    "lowercase timezone",
                    (Consumer<ObjectNode>) it -> it.put("timezone", "america/new_york"),
                    "venue.invalid_timezone"
                ),
                Arguments.of(
                    "fixed-offset timezone",
                    (Consumer<ObjectNode>) it -> it.put("timezone", "+02:00"),
                    "venue.invalid_timezone"
                )
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadableVenueBodies")
        @DisplayName("rejects missing or unreadable JSON bodies")
        void rejectsUnreadableBody(final String label, final String rawBody) throws Exception {
            final long beforeCount = countRows("venues");
            final MvcResult result = sendJson(HttpMethod.POST, "/v1/venues", apiKeyA, rawBody);

            assertError(result, HttpStatus.BAD_REQUEST.value(), "request.invalid_body");
            assertEquals(beforeCount, countRows("venues"));
        }

        static Stream<Arguments> unreadableVenueBodies() {
            return Stream.of(
                Arguments.of("empty body", ""),
                Arguments.of("malformed JSON", "{bad"),
                Arguments.of(
                    "non-numeric coordinate",
                    "{\"name\":\"A\",\"address\":\"B\",\"latitude\":\"north\",\"longitude\":0,"
                        + "\"timezone\":\"UTC\"}"
                )
            );
        }
    }

    /** Tests for {@code POST /v1/venues/{venueId}/reviews}. */
    @Nested
    @DisplayName("POST /v1/venues/{venueId}/reviews")
    class RateVenue {
        @ParameterizedTest(name = "{0}")
        @MethodSource("validReviewCases")
        @DisplayName("saves valid whole-venue and sport reviews with exact user ID preservation")
        void createsValidReview(
            final String label,
            final BiConsumer<ObjectNode, Long> mutator,
            final boolean expectSport
        ) throws Exception {
            final ObjectNode payload = validReviewPayload();
            mutator.accept(payload, offeredSport.getId());

            final long reviewId = postReview(venue.getId(), apiKeyA, payload);
            final Map<String, Object> row = jdbc.queryForMap("""
                SELECT client_id, external_user_id, venue_id, sport_id, rating::integer,
                       comment_content
                FROM reviews
                WHERE id = ?
                """, reviewId);
            assertEquals(clientA.getId(), ((Number) row.get("client_id")).longValue());
            assertEquals(payload.path("externalUserID").asString(), row.get("external_user_id"));
            assertEquals(venue.getId(), ((Number) row.get("venue_id")).longValue());
            assertEquals(
                expectSport ? offeredSport.getId() : null,
                row.get("sport_id") == null ? null : ((Number) row.get("sport_id")).longValue()
            );
            assertEquals(payload.path("rating").asInt(), ((Number) row.get("rating")).intValue());
            assertEquals(payload.path("comment").asString().strip(), row.get("comment_content"));
        }

        static Stream<Arguments> validReviewCases() {
            return Stream.of(
                Arguments.of(
                    "whole-venue with omitted sportId",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> {
                    },
                    false
                ),
                Arguments.of(
                    "whole-venue with explicit null sportId",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.putNull("sportId"),
                    false
                ),
                Arguments.of(
                    "offered sportId",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put("sportId", sportId),
                    true
                ),
                Arguments.of(
                    "externalUserID length 1 and rating 1",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put("externalUserID", "u")
                        .put("rating", 1),
                    false
                ),
                Arguments.of(
                    "externalUserID length 128 and rating 5",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put(
                        "externalUserID",
                        "u".repeat(128)
                    ).put("rating", 5),
                    false
                ),
                Arguments.of(
                    "comment length 1",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put("comment", "X"),
                    false
                ),
                Arguments.of(
                    "comment length 2000",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put(
                        "comment",
                        "C".repeat(2000)
                    ),
                    false
                ),
                Arguments.of(
                    "preserves externalUserID spaces and trims comment",
                    (BiConsumer<ObjectNode, Long>) (it, sportId) -> it.put(
                        "externalUserID",
                        " user-1 "
                    ).put("comment", "  Nice court.  "),
                    false
                )
            );
        }

        @Test
        @DisplayName("upserts within exact scope and isolates by client, user, and sport")
        void upsertsWithinScopeAndIsolatesByClientUserAndSport() throws Exception {
            final long venueReviewId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", " user-1 ").put("rating", 2).put(
                    "comment",
                    "First"
                )
            );
            final Instant createdAt = jdbc.queryForObject(
                "SELECT created_at FROM reviews WHERE id = ?",
                Timestamp.class,
                venueReviewId
            ).toInstant();

            final long updatedVenueReviewId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", " user-1 ").put("rating", 5).put(
                    "comment",
                    "Updated"
                )
            );
            assertEquals(venueReviewId, updatedVenueReviewId);
            final Map<String, Object> updatedRow = jdbc.queryForMap(
                "SELECT rating::integer, comment_content, created_at FROM reviews WHERE id = ?",
                venueReviewId
            );
            assertEquals(5, ((Number) updatedRow.get("rating")).intValue());
            assertEquals("Updated", updatedRow.get("comment_content"));
            assertEquals(createdAt, ((Timestamp) updatedRow.get("created_at")).toInstant());

            final long sportReviewId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", " user-1 ").put(
                    "sportId",
                    offeredSport.getId()
                ).put("rating", 3)
            );
            assertNotEquals(venueReviewId, sportReviewId);
            assertEquals(
                sportReviewId,
                postReview(
                    venue.getId(),
                    apiKeyA,
                    validReviewPayload().put("externalUserID", " user-1 ").put(
                        "sportId",
                        offeredSport.getId()
                    ).put("rating", 4)
                )
            );

            final long trimmedUserId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", "user-1")
            );
            final long caseUserId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", " User-1 ")
            );
            final long clientBReviewId = postReview(
                venue.getId(),
                apiKeyB,
                validReviewPayload().put("externalUserID", " user-1 ")
            );

            assertThat(
                List.of(venueReviewId, sportReviewId, trimmedUserId, caseUserId, clientBReviewId)
            ).doesNotHaveDuplicates();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidReviewPayloads")
        @DisplayName("rejects invalid review fields and unoffered sports without persisting")
        void rejectsInvalidReviewRequest(
            final String label,
            final BiConsumer<ObjectNode, Long> mutator,
            final String expectedErrorCode
        ) throws Exception {
            final long beforeCount = countRows("reviews");
            final ObjectNode payload = validReviewPayload();
            mutator.accept(payload, otherSport.getId());

            final MvcResult result = sendJson(
                HttpMethod.POST,
                "/v1/venues/" + venue.getId() + "/reviews",
                apiKeyA,
                jsonMapper.writeValueAsString(payload)
            );

            assertError(result, HttpStatus.BAD_REQUEST.value(), expectedErrorCode);
            assertEquals(beforeCount, countRows("reviews"));
        }

        static Stream<Arguments> invalidReviewPayloads() {
            return Stream.of(
                Arguments.of(
                    "missing externalUserID",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.remove("externalUserID"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null externalUserID",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.putNull("externalUserID"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "empty externalUserID",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("externalUserID", ""),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "blank externalUserID",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("externalUserID", "   "),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "externalUserID length 129",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put(
                        "externalUserID",
                        "u".repeat(129)
                    ),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "wrong casing externalUserId",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> {
                        it.remove("externalUserID");
                        it.put("externalUserId", "member-1");
                    },
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing rating",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.remove("rating"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null rating",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.putNull("rating"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "rating 0",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("rating", 0),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "rating 6",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("rating", 6),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "missing comment",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.remove("comment"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "null comment",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.putNull("comment"),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "empty comment",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("comment", ""),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "blank comment",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("comment", "   "),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "comment length 2001",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put(
                        "comment",
                        "C".repeat(2001)
                    ),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "sportId 0",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("sportId", 0),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "negative sportId",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("sportId", -1),
                    "request.validation_failed"
                ),
                Arguments.of(
                    "sport not offered by venue",
                    (BiConsumer<ObjectNode, Long>) (it, other) -> it.put("sportId", other),
                    "venue.sport_not_offered"
                )
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadableReviewBodies")
        @DisplayName("rejects unreadable bodies and non-integral ratings")
        void rejectsUnreadableBody(final String label, final String rawBody) throws Exception {
            final long beforeCount = countRows("reviews");
            final MvcResult result = sendJson(
                HttpMethod.POST,
                "/v1/venues/" + venue.getId() + "/reviews",
                apiKeyA,
                rawBody
            );

            assertError(result, HttpStatus.BAD_REQUEST.value(), "request.invalid_body");
            assertEquals(beforeCount, countRows("reviews"));
        }

        static Stream<Arguments> unreadableReviewBodies() {
            return Stream.of(
                Arguments.of("empty body", ""),
                Arguments.of("malformed JSON", "{bad"),
                Arguments.of(
                    "decimal 4.0 rating",
                    "{\"externalUserID\":\"u1\",\"rating\":4.0,\"comment\":\"Good\"}"
                ),
                Arguments.of(
                    "fractional 4.5 rating",
                    "{\"externalUserID\":\"u1\",\"rating\":4.5,\"comment\":\"Good\"}"
                ),
                Arguments.of(
                    "short-overflow rating",
                    "{\"externalUserID\":\"u1\",\"rating\":40000,\"comment\":\"Good\"}"
                ),
                Arguments.of(
                    "string rating",
                    "{\"externalUserID\":\"u1\",\"rating\":\"five\",\"comment\":\"Good\"}"
                )
            );
        }

        @ParameterizedTest(name = "venueId={0} -> {1} {2}")
        @CsvSource({ "999999, 404, venue.not_found", "0, 404, venue.not_found",
                "-1, 404, venue.not_found", "abc, 400, request.invalid_parameter" })
        @DisplayName("rejects missing, non-positive, and non-numeric venue IDs")
        void rejectsInvalidPathVenueId(
            final String venueIdParam,
            final int expectedStatus,
            final String expectedErrorCode
        ) throws Exception {
            final long beforeCount = countRows("reviews");
            final MvcResult result = sendJson(
                HttpMethod.POST,
                "/v1/venues/" + venueIdParam + "/reviews",
                apiKeyA,
                jsonMapper.writeValueAsString(validReviewPayload())
            );

            assertError(result, expectedStatus, expectedErrorCode);
            assertEquals(beforeCount, countRows("reviews"));
        }
    }

    /** Tests for {@code GET /v1/venues/{venueId}/reviews}. */
    @Nested
    @DisplayName("GET /v1/venues/{venueId}/reviews")
    class GetVenueReviews {
        @Test
        @DisplayName("lists all venue reviews across clients ordered by updatedAt desc then id desc")
        void listsReviewsAcrossClientsOrderedByUpdatedAtDescThenIdDesc() throws Exception {
            final Venue otherVenue = createTestVenue("Other Venue");
            postReview(
                otherVenue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", "other-venue-user")
            );

            final long oldestToUpdate = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", "u1").put("rating", 2).put(
                    "comment",
                    "Initial"
                )
            );
            final long tiedLowerId = postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", "u2").put(
                    "sportId",
                    offeredSport.getId()
                ).put("rating", 3).put("comment", "Tied lower")
            );
            final long tiedHigherId = postReview(
                venue.getId(),
                apiKeyB,
                validReviewPayload().put("externalUserID", "u1").put("rating", 4).put(
                    "comment",
                    "Tied higher"
                )
            );

            // Touch all three rows in one UPDATE so the trigger assigns one shared updated_at,
            // then revise one row so its statement_timestamp() is newer.
            jdbc.update(
                "UPDATE reviews SET rating = rating WHERE id IN (?, ?, ?)",
                oldestToUpdate,
                tiedLowerId,
                tiedHigherId
            );
            postReview(
                venue.getId(),
                apiKeyA,
                validReviewPayload().put("externalUserID", "u1").put("rating", 5).put(
                    "comment",
                    "Revised"
                )
            );

            final MvcResult result = sendGet("/v1/venues/" + venue.getId() + "/reviews", apiKeyB);
            assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
            final JsonNode body = parseBody(result);
            assertEquals("Venue reviews retrieved.", body.path("message").asString());
            assertNull(body.get("errorCode"));
            assertEquals(
                jsonMapper.readTree("""
                    [
                      {"id": %d, "rating": 5, "comment": "Revised", "sportId": null},
                      {"id": %d, "rating": 4, "comment": "Tied higher", "sportId": null},
                      {"id": %d, "rating": 3, "comment": "Tied lower", "sportId": %d}
                    ]
                    """.formatted(oldestToUpdate, tiedHigherId, tiedLowerId, offeredSport.getId())),
                body.path("data")
            );
        }

        @Test
        @DisplayName("returns an empty array when the venue has no reviews")
        void returnsEmptyListWhenVenueHasNoReviews() throws Exception {
            final MvcResult result = sendGet("/v1/venues/" + venue.getId() + "/reviews", apiKeyA);
            assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
            final JsonNode body = parseBody(result);
            assertEquals("Venue reviews retrieved.", body.path("message").asString());
            assertNull(body.get("errorCode"));
            assertEquals(jsonMapper.createArrayNode(), body.path("data"));
        }

        @ParameterizedTest(name = "venueId={0} -> {1} {2}")
        @CsvSource({ "999999, 404, venue.not_found", "0, 404, venue.not_found",
                "-1, 404, venue.not_found", "abc, 400, request.invalid_parameter" })
        @DisplayName("rejects missing, non-positive, and non-numeric venue IDs")
        void rejectsInvalidPathVenueId(
            final String venueIdParam,
            final int expectedStatus,
            final String expectedErrorCode
        ) throws Exception {
            final MvcResult result = sendGet("/v1/venues/" + venueIdParam + "/reviews", apiKeyA);
            assertError(result, expectedStatus, expectedErrorCode);
        }
    }
}
