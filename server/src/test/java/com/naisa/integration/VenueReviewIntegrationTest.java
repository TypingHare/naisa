package com.naisa.integration;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.common.Capsule;
import com.naisa.model.entity.Client;
import com.naisa.model.entity.Review;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.ResourceIdResponse;
import com.naisa.model.vo.ReviewResponse;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.ReviewRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Integration tests for submitting and listing venue reviews (Operation 9 and {@code GET
 * /v1/venues/{venueId}/reviews}).
 *
 * @author Vincent Lai, Gemini
 */
@Order(1250)
@Transactional
class VenueReviewIntegrationTest extends IntegrationTest {
    private static final String VALIDATION_ERROR = "request.validation_failed";
    private static final String UNOFFERED_SPORT = "venue.sport_not_offered";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private SportRepository sportRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private VenueSportRepository venueSportRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private EntityManager entityManager;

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

    private static Map<String, Object> validReviewBody() {
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("externalUserID", "member-1");
        body.put("rating", 5);
        body.put("comment", "Great court.");
        return body;
    }

    private static Route reviewsRoute(final Object venueIdParam) {
        return new Route(HttpMethod.GET, "/v1/venues/" + venueIdParam + "/reviews");
    }

    private static Route rateRoute(final Object venueIdParam) {
        return new Route(HttpMethod.POST, "/v1/venues/" + venueIdParam + "/reviews");
    }

    private long submitReview(
        final long targetVenueId,
        final String apiKey,
        final Map<String, Object> body
    ) throws Exception {
        final MvcResponse<ResourceIdResponse> response = sendRequest(
            rateRoute(targetVenueId),
            apiKey,
            body,
            ResourceIdResponse.class
        );
        assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
        final Capsule<ResourceIdResponse> capsule = response.capsule();
        assertEquals("Review saved.", capsule.getMessage());
        assertNull(capsule.getErrorCode());
        final long id = capsule.getData().getId();
        assertThat(id).isPositive();
        return id;
    }

    private Review reloadReview(final long id) {
        entityManager.flush();
        entityManager.clear();
        return reviewRepository.findById(id).orElseThrow();
    }

    private void alignUpdatedAtTimestamps(
        final long firstId,
        final long secondId,
        final long thirdId
    ) {
        entityManager.createNativeQuery(
            "UPDATE reviews SET rating = rating WHERE id IN (?1, ?2, ?3)"
        ).setParameter(1, firstId).setParameter(2, secondId).setParameter(3, thirdId)
            .executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    private static Map<String, Object> singleOverride(final String key, final Object value) {
        final Map<String, Object> map = new HashMap<>();
        map.put(key, value);
        return map;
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
            final Map<String, Object> overrides,
            final boolean expectOfferedSport
        ) throws Exception {
            final Map<String, Object> body = validReviewBody();
            body.putAll(overrides);
            if (expectOfferedSport) {
                body.put("sportId", offeredSport.getId());
            }

            final long reviewId = submitReview(venue.getId(), apiKeyA, body);
            final Review saved = reloadReview(reviewId);
            assertEquals(clientA.getId(), saved.getClient().getId());
            assertEquals(body.get("externalUserID"), saved.getExternalUserId());
            assertEquals(venue.getId(), saved.getVenue().getId());
            assertEquals(
                expectOfferedSport ? offeredSport.getId() : null,
                saved.getSport() == null ? null : saved.getSport().getId()
            );
            assertEquals(((Number) body.get("rating")).shortValue(), saved.getRating());
            assertEquals(String.valueOf(body.get("comment")).strip(), saved.getCommentContent());
        }

        static Stream<Arguments> validReviewCases() {
            return Stream.of(
                Arguments.of("whole-venue with omitted sportId", Map.of(), false),
                Arguments.of(
                    "whole-venue with explicit null sportId",
                    singleOverride("sportId", null),
                    false
                ),
                Arguments.of("offered sportId", Map.of(), true),
                Arguments.of(
                    "externalUserID length 1 and rating 1",
                    Map.of("externalUserID", "u", "rating", 1),
                    false
                ),
                Arguments.of(
                    "externalUserID length 128 and rating 5",
                    Map.of("externalUserID", "u".repeat(128), "rating", 5),
                    false
                ),
                Arguments.of("comment length 1", Map.of("comment", "X"), false),
                Arguments.of("comment length 2000", Map.of("comment", "C".repeat(2000)), false),
                Arguments.of(
                    "preserves externalUserID spaces and trims comment",
                    Map.of("externalUserID", " user-1 ", "comment", "  Nice court.  "),
                    false
                )
            );
        }

        @Test
        @DisplayName("upserts within exact scope and isolates by client, user, and sport")
        void upsertsWithinScopeAndIsolatesByClientUserAndSport() throws Exception {
            final Map<String, Object> initial = validReviewBody();
            initial.put("externalUserID", " user-1 ");
            initial.put("rating", 2);
            initial.put("comment", "First");
            final long venueReviewId = submitReview(venue.getId(), apiKeyA, initial);
            final Instant createdAt = reloadReview(venueReviewId).getCreatedAt();

            final Map<String, Object> updated = validReviewBody();
            updated.put("externalUserID", " user-1 ");
            updated.put("rating", 5);
            updated.put("comment", "Updated");
            final long updatedReviewId = submitReview(venue.getId(), apiKeyA, updated);
            assertEquals(venueReviewId, updatedReviewId);

            final Review refreshed = reloadReview(venueReviewId);
            assertEquals((short) 5, refreshed.getRating());
            assertEquals("Updated", refreshed.getCommentContent());
            assertEquals(createdAt, refreshed.getCreatedAt());

            final Map<String, Object> sportBody = validReviewBody();
            sportBody.put("externalUserID", " user-1 ");
            sportBody.put("sportId", offeredSport.getId());
            sportBody.put("rating", 3);
            final long sportReviewId = submitReview(venue.getId(), apiKeyA, sportBody);
            assertNotEquals(venueReviewId, sportReviewId);

            sportBody.put("rating", 4);
            assertEquals(sportReviewId, submitReview(venue.getId(), apiKeyA, sportBody));

            final Map<String, Object> trimmedUser = validReviewBody();
            trimmedUser.put("externalUserID", "user-1");
            final long trimmedUserId = submitReview(venue.getId(), apiKeyA, trimmedUser);

            final Map<String, Object> caseUser = validReviewBody();
            caseUser.put("externalUserID", " User-1 ");
            final long caseUserId = submitReview(venue.getId(), apiKeyA, caseUser);

            final Map<String, Object> clientBBody = validReviewBody();
            clientBBody.put("externalUserID", " user-1 ");
            final long clientBReviewId = submitReview(venue.getId(), apiKeyB, clientBBody);

            assertThat(
                List.of(venueReviewId, sportReviewId, trimmedUserId, caseUserId, clientBReviewId)
            ).doesNotHaveDuplicates();
        }

        @ParameterizedTest(name = "missing {0}")
        @ValueSource(strings = { "externalUserID", "rating", "comment" })
        @DisplayName("rejects missing required fields without persisting")
        void rejectsMissingRequiredField(final String field) throws Exception {
            final long beforeCount = reviewRepository.count();
            final Map<String, Object> body = validReviewBody();
            body.remove(field);

            final MvcResponse<Void> response = sendRequest(
                rateRoute(venue.getId()),
                apiKeyA,
                body,
                Void.class
            );
            assertErrorResponse(response, HttpStatus.BAD_REQUEST, VALIDATION_ERROR);
            assertEquals(beforeCount, reviewRepository.count());
        }

        @Test
        @DisplayName("rejects camelCase externalUserId key without persisting")
        void rejectsWrongUserIdFieldCasing() throws Exception {
            final long beforeCount = reviewRepository.count();
            final Map<String, Object> body = validReviewBody();
            body.remove("externalUserID");
            body.put("externalUserId", "member-1");

            final MvcResponse<Void> response = sendRequest(
                rateRoute(venue.getId()),
                apiKeyA,
                body,
                Void.class
            );
            assertErrorResponse(response, HttpStatus.BAD_REQUEST, VALIDATION_ERROR);
            assertEquals(beforeCount, reviewRepository.count());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidFieldValues")
        @DisplayName("rejects invalid field values without persisting")
        void rejectsInvalidFieldValue(final String label, final String field, final Object value)
            throws Exception {
            final long beforeCount = reviewRepository.count();
            final Map<String, Object> body = validReviewBody();
            body.put(field, value);

            final MvcResponse<Void> response = sendRequest(
                rateRoute(venue.getId()),
                apiKeyA,
                body,
                Void.class
            );
            assertErrorResponse(response, HttpStatus.BAD_REQUEST, VALIDATION_ERROR);
            assertEquals(beforeCount, reviewRepository.count());
        }

        static Stream<Arguments> invalidFieldValues() {
            return Stream.of(
                Arguments.of("null externalUserID", "externalUserID", null),
                Arguments.of("empty externalUserID", "externalUserID", ""),
                Arguments.of("blank externalUserID", "externalUserID", "   "),
                Arguments.of("externalUserID length 129", "externalUserID", "u".repeat(129)),
                Arguments.of("null rating", "rating", null),
                Arguments.of("rating 0", "rating", 0),
                Arguments.of("rating 6", "rating", 6),
                Arguments.of("null comment", "comment", null),
                Arguments.of("empty comment", "comment", ""),
                Arguments.of("blank comment", "comment", "   "),
                Arguments.of("comment length 2001", "comment", "C".repeat(2001)),
                Arguments.of("sportId 0", "sportId", 0),
                Arguments.of("negative sportId", "sportId", -1)
            );
        }

        @Test
        @DisplayName("rejects a sport not offered by the venue")
        void rejectsSportNotOfferedByVenue() throws Exception {
            final long beforeCount = reviewRepository.count();
            final Map<String, Object> body = validReviewBody();
            body.put("sportId", otherSport.getId());

            final MvcResponse<Void> response = sendRequest(
                rateRoute(venue.getId()),
                apiKeyA,
                body,
                Void.class
            );
            assertErrorResponse(response, HttpStatus.BAD_REQUEST, UNOFFERED_SPORT);
            assertEquals(beforeCount, reviewRepository.count());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadableBodies")
        @DisplayName("rejects unreadable bodies and non-integral ratings")
        void rejectsUnreadableBody(final String label, final String rawBody) throws Exception {
            final long beforeCount = reviewRepository.count();
            final MvcResponse<Void> response = sendRequest(
                rateRoute(venue.getId()),
                apiKeyA,
                rawBody,
                Void.class
            );

            assertErrorResponse(response, HttpStatus.BAD_REQUEST, "request.invalid_body");
            assertEquals(beforeCount, reviewRepository.count());
        }

        static Stream<Arguments> unreadableBodies() {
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
            final long beforeCount = reviewRepository.count();
            final MvcResponse<Void> response = sendRequest(
                rateRoute(venueIdParam),
                apiKeyA,
                validReviewBody(),
                Void.class
            );

            assertErrorResponse(response, HttpStatus.valueOf(expectedStatus), expectedErrorCode);
            assertEquals(beforeCount, reviewRepository.count());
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
            final Map<String, Object> otherBody = validReviewBody();
            otherBody.put("externalUserID", "other-venue-user");
            submitReview(otherVenue.getId(), apiKeyA, otherBody);

            final Map<String, Object> firstBody = validReviewBody();
            firstBody.put("externalUserID", "u1");
            firstBody.put("rating", 2);
            firstBody.put("comment", "Initial");
            final long oldestToUpdate = submitReview(venue.getId(), apiKeyA, firstBody);

            final Map<String, Object> secondBody = validReviewBody();
            secondBody.put("externalUserID", "u2");
            secondBody.put("sportId", offeredSport.getId());
            secondBody.put("rating", 3);
            secondBody.put("comment", "Tied lower");
            final long tiedLowerId = submitReview(venue.getId(), apiKeyA, secondBody);

            final Map<String, Object> thirdBody = validReviewBody();
            thirdBody.put("externalUserID", "u1");
            thirdBody.put("rating", 4);
            thirdBody.put("comment", "Tied higher");
            final long tiedHigherId = submitReview(venue.getId(), apiKeyB, thirdBody);

            // Force one shared updated_at timestamp via a bulk UPDATE, then revise oldestToUpdate
            // so its newer statement_timestamp() places it first while the other two tie-break by
            // id.
            alignUpdatedAtTimestamps(oldestToUpdate, tiedLowerId, tiedHigherId);
            firstBody.put("rating", 5);
            firstBody.put("comment", "Revised");
            submitReview(venue.getId(), apiKeyA, firstBody);

            final MvcResponse<ReviewResponse[]> response = sendRequest(
                reviewsRoute(venue.getId()),
                apiKeyB,
                null,
                ReviewResponse[].class
            );
            assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
            final Capsule<ReviewResponse[]> capsule = response.capsule();
            assertEquals("Venue reviews retrieved.", capsule.getMessage());
            assertNull(capsule.getErrorCode());
            assertThat(capsule.getData()).extracting(
                ReviewResponse::getId,
                ReviewResponse::getRating,
                ReviewResponse::getComment,
                ReviewResponse::getSportId
            ).containsExactly(
                tuple(oldestToUpdate, (short) 5, "Revised", null),
                tuple(tiedHigherId, (short) 4, "Tied higher", null),
                tuple(tiedLowerId, (short) 3, "Tied lower", offeredSport.getId())
            );
        }

        @Test
        @DisplayName("returns an empty array when the venue has no reviews")
        void returnsEmptyListWhenVenueHasNoReviews() throws Exception {
            final MvcResponse<ReviewResponse[]> response = sendRequest(
                reviewsRoute(venue.getId()),
                apiKeyA,
                null,
                ReviewResponse[].class
            );
            assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
            final Capsule<ReviewResponse[]> capsule = response.capsule();
            assertEquals("Venue reviews retrieved.", capsule.getMessage());
            assertNull(capsule.getErrorCode());
            assertThat(capsule.getData()).isEmpty();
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
            final MvcResponse<Void> response = sendRequest(
                reviewsRoute(venueIdParam),
                apiKeyA,
                null,
                Void.class
            );
            assertErrorResponse(response, HttpStatus.valueOf(expectedStatus), expectedErrorCode);
        }
    }
}
