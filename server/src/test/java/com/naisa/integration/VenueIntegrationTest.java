package com.naisa.integration;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.common.Capsule;
import com.naisa.constant.VenueConstant;
import com.naisa.model.vo.CompareVenuesResponse;
import com.naisa.model.vo.VenueComparisonResponse;
import com.naisa.model.vo.VenueSearchResultResponse;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests venue API endpoints and the venue data available after startup.
 *
 * @author James Chen, Codex, Vincent Lai, Codex
 */
@Order(1000)
class VenueIntegrationTest extends IntegrationTest {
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

    @Test
    void postingARevisedSportReviewUpdatesTheCommittedRow() throws Exception {
        final String apiKey = jdbc.queryForObject(
            "SELECT api_key FROM clients WHERE id = 1",
            String.class
        );
        final String user = UUID.randomUUID().toString();
        final ObjectNode review = jsonMapper.createObjectNode().put("externalUserID", user).put(
            "sportId",
            1
        );
        try {
            final long id = postReview(apiKey, review.put("rating", 1).put("comment", "First"));
            assertThat(postReview(apiKey, review.put("rating", 5).put("comment", "Revised")))
                .isEqualTo(id);
            assertThat(jdbc.queryForMap("""
                SELECT id, rating::integer, comment_content FROM reviews
                WHERE client_id = 1 AND venue_id = 1 AND sport_id = 1 AND external_user_id = ?
                """, user)).containsEntry("id", id).containsEntry("rating", 5).containsEntry(
                "comment_content",
                "Revised"
            );
        } finally {
            jdbc.update("DELETE FROM reviews WHERE client_id = 1 AND external_user_id = ?", user);
        }
    }

    private long postReview(final String apiKey, final ObjectNode review) throws Exception {
        final String response = mvc.perform(
            post("/v1/venues/1/reviews").header("Authorization", "Bearer " + apiKey).contentType(
                MediaType.APPLICATION_JSON
            ).content(jsonMapper.writeValueAsString(review))
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(response).get("data").get("id").asLong();
    }

    @Test
    @Transactional
    @Sql("repository-fixture.sql")
    void listsOnlyTheRequestedVenuesReviewsWithTheLatestRevisionFirst() throws Exception {
        jdbc.update("UPDATE reviews SET rating = 5, comment_content = 'Revised' WHERE id = -4");
        final MvcResponse<JsonNode> response = sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/-1/reviews"),
            JsonNode.class
        );

        assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
        assertNull(response.capsule().getErrorCode());
        assertEquals(jsonMapper.readTree("""
            [
              {"id": -4, "rating": 5, "comment": "Revised", "sportId": null},
              {"id": -1, "rating": 1, "comment": null, "sportId": null},
              {"id": -2, "rating": 2, "comment": null, "sportId": -1},
              {"id": -3, "rating": 3, "comment": null, "sportId": null}
            ]
            """), response.capsule().getData());
    }

    @Test
    @Transactional
    @Sql("repository-fixture.sql")
    void returnsAnEmptyReviewListForAVenueWithoutRatings() throws Exception {
        final MvcResponse<JsonNode> response = sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/-3/reviews"),
            JsonNode.class
        );

        assertEquals(HttpStatus.OK.value(), response.mvcResult().getResponse().getStatus());
        assertEquals(jsonMapper.createArrayNode(), response.capsule().getData());
    }

    @Test
    void returnsNotFoundForReviewsOfAMissingVenue() throws Exception {
        final MvcResponse<JsonNode> response = sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/-99/reviews"),
            JsonNode.class
        );

        assertEquals(HttpStatus.NOT_FOUND.value(), response.mvcResult().getResponse().getStatus());
        assertEquals("venue.not_found", response.capsule().getErrorCode());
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
}
