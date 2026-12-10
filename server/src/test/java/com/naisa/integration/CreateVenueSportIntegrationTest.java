package com.naisa.integration;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.model.entity.Sport;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.VenueResponse;
import com.naisa.model.vo.VenueSportResponse;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the optional sport offering accepted by {@code POST /v1/venues}.
 *
 * <p>
 * The venue fields themselves are covered by the other venue-creation tests; this class covers
 * {@code sportId}, {@code hourlyPrice}, {@code isIndoor}, and {@code hasLighting}.
 *
 * @author Vincent Lai, Claude
 */
@Order(1210)
@Transactional
class CreateVenueSportIntegrationTest extends IntegrationTest {
    private static final String VALIDATION_ERROR = "request.validation_failed";
    private static final String INVALID_BODY = "request.invalid_body";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private SportRepository sportRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private VenueSportRepository venueSportRepository;

    private String apiKey;
    private Sport sport;

    @BeforeEach
    void loadFixtures() {
        apiKey = clientRepository.findAll(Sort.by("id")).get(0).getApiKey();
        sport = sportRepository.findAll(Sort.by("id")).get(0);
    }

    private MvcResult postVenue(final Map<String, Object> sportFields) throws Exception {
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "Sport Court");
        body.put("address", "1 Court Street, New York, NY");
        body.put("latitude", 40.81);
        body.put("longitude", -73.96);
        body.put("timezone", "America/New_York");
        body.putAll(sportFields);
        return mvc.perform(
            MockMvcRequestBuilders.post("/v1/venues").header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON).content(
                    jsonMapper.writeValueAsString(body)
                )
        ).andReturn();
    }

    private String errorCodeOf(final MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString()).path("errorCode")
            .asString();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validOfferings")
    @DisplayName("creates the venue together with its sport offering")
    void createsVenueWithSportOffering(final String label, final Map<String, Object> fields)
        throws Exception {
        final Map<String, Object> sportFields = new LinkedHashMap<>(fields);
        sportFields.put("sportId", sport.getId());

        final MvcResult result = postVenue(sportFields);

        assertEquals(HttpStatus.CREATED.value(), result.getResponse().getStatus());
        final long venueId = jsonMapper.readTree(result.getResponse().getContentAsString()).path(
            "data"
        ).path("id").asLong();
        final List<VenueSport> offerings = venueSportRepository.findByVenueId(venueId);
        assertThat(offerings).hasSize(1);
        final VenueSport offering = offerings.get(0);
        assertEquals(sport.getId(), offering.getSport().getId());
        assertThat(offering.getPrice()).isEqualByComparingTo(
            (BigDecimal) fields.get("hourlyPrice")
        );
        assertEquals(fields.get("isIndoor"), offering.getIsIndoor());
        assertEquals(fields.get("hasLighting"), offering.getHasLighting());

        // The new offering is visible through the public venue lookup.
        final MvcResponse<VenueResponse> lookup = sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/" + venueId),
            VenueResponse.class
        );
        assertThat(lookup.capsule().getData().getSports()).extracting(
            VenueSportResponse::getSportId
        ).containsExactly(sport.getId());
    }

    static Stream<Arguments> validOfferings() {
        return Stream.of(
            Arguments.of(
                "price 0 (lower boundary), outdoor, lighting unknown",
                Map.of("hourlyPrice", BigDecimal.ZERO, "isIndoor", false)
            ),
            Arguments.of(
                "price with two decimals, indoor, lit",
                Map.of(
                    "hourlyPrice",
                    new BigDecimal("12.50"),
                    "isIndoor",
                    true,
                    "hasLighting",
                    true
                )
            ),
            Arguments.of(
                "price at 10 integer digits, outdoor, unlit",
                Map.of(
                    "hourlyPrice",
                    new BigDecimal("9999999999.99"),
                    "isIndoor",
                    false,
                    "hasLighting",
                    false
                )
            )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidOfferings")
    @DisplayName("rejects incomplete or invalid sport fields without saving anything")
    void rejectsInvalidSportFields(
        final String label,
        final Map<String, Object> sportFields,
        final String expectedErrorCode
    ) throws Exception {
        final long venuesBefore = venueRepository.count();
        final long offeringsBefore = venueSportRepository.count();

        final MvcResult result = postVenue(sportFields);

        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        assertEquals(expectedErrorCode, errorCodeOf(result));
        assertEquals(venuesBefore, venueRepository.count());
        assertEquals(offeringsBefore, venueSportRepository.count());
    }

    static Stream<Arguments> invalidOfferings() {
        return Stream.of(
            Arguments.of(
                "sportId without hourlyPrice",
                Map.of("sportId", 1, "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "sportId without isIndoor",
                Map.of("sportId", 1, "hourlyPrice", 10),
                VALIDATION_ERROR
            ),
            Arguments.of("sportId alone", Map.of("sportId", 1), VALIDATION_ERROR),
            Arguments.of(
                "hourlyPrice without sportId",
                Map.of("hourlyPrice", 10, "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of("isIndoor without sportId", Map.of("isIndoor", true), VALIDATION_ERROR),
            Arguments.of(
                "hasLighting without sportId",
                Map.of("hasLighting", false),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "sportId 0",
                Map.of("sportId", 0, "hourlyPrice", 10, "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "negative sportId",
                Map.of("sportId", -1, "hourlyPrice", 10, "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "negative hourlyPrice",
                Map.of("sportId", 1, "hourlyPrice", new BigDecimal("-0.01"), "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "hourlyPrice with three decimals",
                Map.of("sportId", 1, "hourlyPrice", new BigDecimal("12.345"), "isIndoor", true),
                VALIDATION_ERROR
            ),
            Arguments.of(
                "non-numeric hourlyPrice",
                Map.of("sportId", 1, "hourlyPrice", "cheap", "isIndoor", true),
                INVALID_BODY
            ),
            Arguments.of(
                "non-boolean isIndoor",
                Map.of("sportId", 1, "hourlyPrice", 10, "isIndoor", "yes"),
                INVALID_BODY
            )
        );
    }

    @Test
    @DisplayName("rejects an unknown sport with 404 and creates no venue")
    void rejectsUnknownSportWithoutCreatingAVenue() throws Exception {
        final long venuesBefore = venueRepository.count();
        final long offeringsBefore = venueSportRepository.count();

        final MvcResult result = postVenue(
            Map.of("sportId", 999_999_999L, "hourlyPrice", 10, "isIndoor", true)
        );

        assertEquals(HttpStatus.NOT_FOUND.value(), result.getResponse().getStatus());
        assertEquals("sport.not_found", errorCodeOf(result));
        assertEquals(venuesBefore, venueRepository.count());
        assertEquals(offeringsBefore, venueSportRepository.count());
    }
}
