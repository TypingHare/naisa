package com.naisa.integration;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.naisa.constant.VenueConstant;
import com.naisa.model.entity.Client;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.CrowdStatusResponse;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the crowd report and crowd status endpoints against the test database.
 *
 * <p>
 * Each test creates a fresh venue that offers one seeded sport, so reports from other tests and
 * seed data never affect the results. Reports are sent with the API keys of two seeded clients to
 * check that the service tells client instances apart.
 *
 * @author Emily Wang, Claude Code
 */
@Order(1100)
class CrowdIntegrationTest extends IntegrationTest {
    @Autowired
    private ClientRepository clientRepository;
    @Autowired
    private VenueRepository venueRepository;
    @Autowired
    private SportRepository sportRepository;
    @Autowired
    private VenueSportRepository venueSportRepository;

    private String apiKeyA;
    private String apiKeyB;
    private Long venueId;
    private Long offeredSportId;
    private Long otherSportId;

    @BeforeEach
    void createVenueAndLoadClients() {
        final List<Client> clients = clientRepository.findAll(Sort.by("id"));
        apiKeyA = clients.get(0).getApiKey();
        apiKeyB = clients.get(1).getApiKey();

        final List<Sport> sports = sportRepository.findAll(Sort.by("id"));
        offeredSportId = sports.get(0).getId();
        otherSportId = sports.get(1).getId();

        final Venue venue = venueRepository.save(Beans.create(Venue.class, it -> {
            it.setName("Crowd Test Court");
            it.setAddress("1 Test Street");
            it.setLatitude(10.0);
            it.setLongitude(10.0);
            it.setTimezone(VenueConstant.REQUEST_TIMEZONE);
        }));
        venueId = venue.getId();
        venueSportRepository.save(Beans.create(VenueSport.class, it -> {
            it.setVenue(venue);
            it.setSport(sports.get(0));
            it.setPrice(BigDecimal.TEN);
            it.setIsIndoor(true);
        }));
    }

    private MvcResult report(final String apiKey, final Object venueId, final Object body)
        throws Exception {
        return mvc.perform(
            MockMvcRequestBuilders.post("/v1/venues/" + venueId + "/crowd-reports").header(
                "Authorization",
                "Bearer " + apiKey
            ).contentType(MediaType.APPLICATION_JSON).content(
                body instanceof String text ? text : jsonMapper.writeValueAsString(body)
            )
        ).andReturn();
    }

    private static Map<String, Object> body(final String user, final String level) {
        final Map<String, Object> body = new HashMap<>();
        body.put("externalUserId", user);
        body.put("crowdLevel", level);
        return body;
    }

    private JsonNode json(final MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private MvcResponse<CrowdStatusResponse> status(final String query) throws Exception {
        return sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/" + venueId + "/crowd-status" + query),
            CrowdStatusResponse.class
        );
    }

    /**
     * POST /v1/venues/{venueId}/crowd-reports.
     *
     * <p>
     * Partitions: venue-wide or sport-specific report (valid); externalUserId of length 1 and 128
     * (valid boundaries), 129, empty, blank, or missing (invalid); crowdLevel in the five levels
     * (valid) or lower case, unknown, or missing (invalid); sportId offered (valid), not offered,
     * zero, or negative (invalid); path venueId unknown, zero, negative, or not a number (invalid);
     * unreadable JSON.
     */
    @Nested
    @DisplayName("POST crowd-reports")
    class ReportCrowd {
        @Test
        @DisplayName("creates a venue-wide report")
        void createsVenueWideReport() throws Exception {
            final MvcResult result = report(apiKeyA, venueId, body("alice", "BUSY"));

            assertEquals(201, result.getResponse().getStatus());
            assertTrue(json(result).path("data").path("id").asLong() > 0);
        }

        @Test
        @DisplayName("creates a report for a sport the venue offers")
        void createsSportReport() throws Exception {
            final Map<String, Object> body = body("alice", "LIGHT");
            body.put("sportId", offeredSportId);

            assertEquals(201, report(apiKeyA, venueId, body).getResponse().getStatus());
        }

        @ParameterizedTest(name = "length {0}")
        @ValueSource(ints = { 1, 128 })
        @DisplayName("accepts externalUserId lengths at the boundaries")
        void acceptsUserIdBoundaries(final int length) throws Exception {
            final MvcResult result = report(apiKeyA, venueId, body("u".repeat(length), "EMPTY"));

            assertEquals(201, result.getResponse().getStatus());
        }

        static Stream<Arguments> invalidBodies() {
            final Map<String, Object> missingUser = body("alice", "BUSY");
            missingUser.remove("externalUserId");
            final Map<String, Object> missingLevel = body("alice", "BUSY");
            missingLevel.remove("crowdLevel");
            final Map<String, Object> zeroSport = body("alice", "BUSY");
            zeroSport.put("sportId", 0);
            final Map<String, Object> negativeSport = body("alice", "BUSY");
            negativeSport.put("sportId", -1);
            return Stream.of(
                Arguments.of("externalUserId of 129 characters", body("u".repeat(129), "BUSY")),
                Arguments.of("empty externalUserId", body("", "BUSY")),
                Arguments.of("blank externalUserId", body("   ", "BUSY")),
                Arguments.of("missing externalUserId", missingUser),
                Arguments.of("lower-case crowdLevel", body("alice", "busy")),
                Arguments.of("unknown crowdLevel", body("alice", "LOUD")),
                Arguments.of("missing crowdLevel", missingLevel),
                Arguments.of("sportId of 0", zeroSport),
                Arguments.of("negative sportId", negativeSport)
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("rejects invalid fields with request.validation_failed")
        void rejectsInvalidFields(final String description, final Map<String, Object> body)
            throws Exception {
            final MvcResult result = report(apiKeyA, venueId, body);

            assertEquals(400, result.getResponse().getStatus());
            assertEquals("request.validation_failed", json(result).path("errorCode").asString());
        }

        @Test
        @DisplayName("rejects unreadable JSON with request.invalid_body")
        void rejectsUnreadableJson() throws Exception {
            final MvcResult result = report(apiKeyA, venueId, "{not json");

            assertEquals(400, result.getResponse().getStatus());
            assertEquals("request.invalid_body", json(result).path("errorCode").asString());
        }

        @Test
        @DisplayName("rejects a sport the venue does not offer")
        void rejectsSportNotOffered() throws Exception {
            final Map<String, Object> body = body("alice", "BUSY");
            body.put("sportId", otherSportId);
            final MvcResult result = report(apiKeyA, venueId, body);

            assertEquals(400, result.getResponse().getStatus());
            assertEquals("venue.sport_not_offered", json(result).path("errorCode").asString());
        }

        @Test
        @DisplayName("rejects an unknown venue")
        void rejectsUnknownVenue() throws Exception {
            final MvcResult result = report(apiKeyA, 999_999_999L, body("alice", "BUSY"));

            assertEquals(404, result.getResponse().getStatus());
            assertEquals("venue.not_found", json(result).path("errorCode").asString());
        }

        @ParameterizedTest(name = "venueId {0}")
        @CsvSource({ "0, 404, venue.not_found", "-1, 404, venue.not_found",
                "abc, 400, request.invalid_parameter" })
        @DisplayName("rejects a path venue ID that is not positive or not a number")
        void rejectsInvalidPathVenueId(
            final String pathVenueId,
            final int expectedStatus,
            final String expectedErrorCode
        ) throws Exception {
            final MvcResult result = report(apiKeyA, pathVenueId, body("alice", "BUSY"));

            assertEquals(expectedStatus, result.getResponse().getStatus());
            assertEquals(expectedErrorCode, json(result).path("errorCode").asString());
        }
    }

    /**
     * GET /v1/venues/{venueId}/crowd-status.
     *
     * <p>
     * Partitions: no reports, one report, repeated reports from one reporter, the same user name
     * from two clients, venue-wide only versus venue-wide plus sport reports; path venueId unknown,
     * zero, negative, or not a number (invalid); sportId not offered, zero, negative, or not a
     * number (invalid). The 120-minute window cannot be reached through the API and is covered by
     * the unit test {@code usesTwoHourCutoff}.
     */
    @Nested
    @DisplayName("GET crowd-status")
    class GetCrowdStatus {
        @Test
        @DisplayName("returns UNKNOWN for a venue without reports")
        void unknownWithoutReports() throws Exception {
            final CrowdStatusResponse status = status("").capsule().getData();

            assertEquals("UNKNOWN", status.getSource());
            assertEquals(0, status.getReportCount());
            assertNull(status.getCrowdLevel());
        }

        @Test
        @DisplayName("returns the level of a single report")
        void singleReport() throws Exception {
            report(apiKeyA, venueId, body("alice", "BUSY"));
            final CrowdStatusResponse status = status("").capsule().getData();

            assertEquals("LIVE", status.getSource());
            assertEquals(1, status.getReportCount());
            assertEquals("BUSY", status.getCrowdLevel());
        }

        @Test
        @DisplayName("keeps only the latest report from the same client and user")
        void latestReportPerReporter() throws Exception {
            report(apiKeyA, venueId, body("alice", "PACKED"));
            report(apiKeyA, venueId, body("alice", "EMPTY"));
            final CrowdStatusResponse status = status("").capsule().getData();

            assertEquals(1, status.getReportCount());
            assertEquals("EMPTY", status.getCrowdLevel());
        }

        @Test
        @DisplayName("counts the same user name from two clients as two reporters")
        void separatesClients() throws Exception {
            report(apiKeyA, venueId, body("alice", "LIGHT"));
            report(apiKeyB, venueId, body("alice", "BUSY"));
            final CrowdStatusResponse status = status("").capsule().getData();

            assertEquals(2, status.getReportCount());
            assertEquals("MODERATE", status.getCrowdLevel()); // (1 + 3) / 2 = 2
        }

        @Test
        @DisplayName("includes sport reports only when the sport is requested")
        void sportReportsNeedSportId() throws Exception {
            report(apiKeyA, venueId, body("alice", "EMPTY"));
            final Map<String, Object> sportBody = body("bob", "BUSY");
            sportBody.put("sportId", offeredSportId);
            report(apiKeyA, venueId, sportBody);

            final CrowdStatusResponse venueWide = status("").capsule().getData();
            assertEquals(1, venueWide.getReportCount());
            assertEquals("EMPTY", venueWide.getCrowdLevel());

            final CrowdStatusResponse forSport = status("?sportId=" + offeredSportId).capsule()
                .getData();
            assertEquals(2, forSport.getReportCount());
            assertEquals("MODERATE", forSport.getCrowdLevel()); // (0.5 * 0 + 1 * 3) / 1.5 = 2
        }

        @Test
        @DisplayName("rejects an unknown venue")
        void rejectsUnknownVenue() throws Exception {
            final MvcResponse<CrowdStatusResponse> response = sendRequest(
                new Route(HttpMethod.GET, "/v1/venues/999999999/crowd-status"),
                CrowdStatusResponse.class
            );

            assertEquals(404, response.mvcResult().getResponse().getStatus());
            assertEquals("venue.not_found", response.capsule().getErrorCode());
        }

        @Test
        @DisplayName("rejects a sport the venue does not offer")
        void rejectsSportNotOffered() throws Exception {
            final MvcResponse<CrowdStatusResponse> response = status("?sportId=" + otherSportId);

            assertEquals(400, response.mvcResult().getResponse().getStatus());
            assertEquals("venue.sport_not_offered", response.capsule().getErrorCode());
        }

        @ParameterizedTest(name = "venueId {0}")
        @CsvSource({ "0, 404, venue.not_found", "-1, 404, venue.not_found",
                "abc, 400, request.invalid_parameter" })
        @DisplayName("rejects a path venue ID that is not positive or not a number")
        void rejectsInvalidPathVenueId(
            final String pathVenueId,
            final int expectedStatus,
            final String expectedErrorCode
        ) throws Exception {
            final MvcResponse<CrowdStatusResponse> response = sendRequest(
                new Route(HttpMethod.GET, "/v1/venues/" + pathVenueId + "/crowd-status"),
                CrowdStatusResponse.class
            );

            assertEquals(expectedStatus, response.mvcResult().getResponse().getStatus());
            assertEquals(expectedErrorCode, response.capsule().getErrorCode());
        }

        @ParameterizedTest(name = "sportId {0}")
        @CsvSource({ "0, venue.sport_not_offered", "-1, venue.sport_not_offered",
                "abc, request.invalid_parameter" })
        @DisplayName("rejects a sportId that is not positive or not a number")
        void rejectsInvalidSportId(final String sportId, final String expectedErrorCode)
            throws Exception {
            final MvcResponse<CrowdStatusResponse> response = status("?sportId=" + sportId);

            assertEquals(400, response.mvcResult().getResponse().getStatus());
            assertEquals(expectedErrorCode, response.capsule().getErrorCode());
        }
    }
}
