package com.naisa.integration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.naisa.constant.VenueConstant;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.CompareVenuesResponse;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests GET /v1/venues/comparison against the test database.
 *
 * <p>
 * Each test creates five venues that offer the same seeded sport, so distances, prices, and crowd
 * reports are known exactly and do not depend on seed data. Venue {@code i} is about 1 km further
 * away and {@code $10} cheaper than venue {@code i - 1}, so the nearest venue is the first and the
 * cheapest is the last.
 *
 * <p>
 * Partitions: 2 and 5 venues (valid boundaries), 1 and 6 venues (invalid boundaries), duplicate
 * IDs, venue IDs that are zero, negative, or not numbers, unknown venue; sportId unknown, not
 * offered, zero, negative, or not a number; latitude and longitude at and just beyond their limits
 * or not numbers; each parameter missing; crowd reports deciding the least crowded venue.
 *
 * @author Emily Wang, Claude Code
 */
@Order(1200)
class VenueComparisonIntegrationTest extends IntegrationTest {
    private static final double LATITUDE = 20.0;
    private static final double LONGITUDE = 20.0;

    @Autowired
    private ClientRepository clientRepository;
    @Autowired
    private VenueRepository venueRepository;
    @Autowired
    private SportRepository sportRepository;
    @Autowired
    private VenueSportRepository venueSportRepository;

    private Long sportId;
    private final List<Long> venueIds = new ArrayList<>();

    @BeforeEach
    void createVenues() {
        final Sport sport = sportRepository.findAll(Sort.by("id")).getFirst();
        sportId = sport.getId();
        venueIds.clear();
        for (int i = 0; i < 5; i++) {
            final double latitude = LATITUDE + 0.009 * (i + 1); // about 1 km per step
            final BigDecimal price = BigDecimal.valueOf(50 - 10 * i);
            final Venue venue = venueRepository.save(Beans.create(Venue.class, it -> {
                it.setName("Comparison Court");
                it.setAddress("1 Test Street");
                it.setLatitude(latitude);
                it.setLongitude(LONGITUDE);
                it.setTimezone(VenueConstant.REQUEST_TIMEZONE);
            }));
            venueSportRepository.save(Beans.create(VenueSport.class, it -> {
                it.setVenue(venue);
                it.setSport(sport);
                it.setPrice(price);
                it.setIsIndoor(false);
            }));
            venueIds.add(venue.getId());
        }
    }

    private MvcResponse<CompareVenuesResponse> compare(
        final List<Long> ids,
        final long sportId,
        final double latitude,
        final double longitude
    ) throws Exception {
        final String path = "/v1/venues/comparison?venueIds=" + ids.stream().map(String::valueOf)
            .collect(Collectors.joining(",")) + "&sportId=" + sportId + "&latitude=" + latitude
            + "&longitude=" + longitude;
        return sendRequest(new Route(HttpMethod.GET, path), CompareVenuesResponse.class);
    }

    private MvcResponse<CompareVenuesResponse> compare(final List<Long> ids) throws Exception {
        return compare(ids, sportId, LATITUDE, LONGITUDE);
    }

    private static int status(final MvcResponse<?> response) {
        return response.mvcResult().getResponse().getStatus();
    }

    @Test
    @DisplayName("compares two venues (lower boundary)")
    void comparesTwoVenues() throws Exception {
        final CompareVenuesResponse result = compare(venueIds.subList(0, 2)).capsule().getData();

        assertEquals(2, result.getVenueComparisonResponses().size());
        assertEquals(venueIds.get(0), result.getNearestVenueIds().getFirst());
        assertEquals(venueIds.get(1), result.getCheapestVenueIds().getFirst());
    }

    @Test
    @DisplayName("compares five venues (upper boundary)")
    void comparesFiveVenues() throws Exception {
        final CompareVenuesResponse result = compare(venueIds).capsule().getData();

        assertEquals(5, result.getVenueComparisonResponses().size());
        assertEquals(venueIds.get(0), result.getNearestVenueIds().getFirst());
        assertEquals(venueIds.get(4), result.getCheapestVenueIds().getFirst());
    }

    @Test
    @DisplayName("rejects one venue and six venues")
    void rejectsTooFewOrTooMany() throws Exception {
        final List<Long> six = new ArrayList<>(venueIds);
        six.add(999_999_999L);

        for (final List<Long> ids : List.of(venueIds.subList(0, 1), six)) {
            final MvcResponse<CompareVenuesResponse> response = compare(ids);
            assertEquals(400, status(response), () -> ids.size() + " venues");
            assertEquals("request.validation_failed", response.capsule().getErrorCode());
        }
    }

    @Test
    @DisplayName("rejects duplicate venue IDs")
    void rejectsDuplicateIds() throws Exception {
        final MvcResponse<CompareVenuesResponse> response = compare(
            List.of(venueIds.get(0), venueIds.get(0))
        );

        assertEquals(400, status(response));
        assertEquals("request.validation_failed", response.capsule().getErrorCode());
    }

    @Test
    @DisplayName("rejects an unknown venue")
    void rejectsUnknownVenue() throws Exception {
        final MvcResponse<CompareVenuesResponse> response = compare(
            List.of(venueIds.get(0), 999_999_999L)
        );

        assertEquals(404, status(response));
        assertEquals("venue.not_found", response.capsule().getErrorCode());
    }

    @Test
    @DisplayName("rejects an unknown sport")
    void rejectsUnknownSport() throws Exception {
        final MvcResponse<CompareVenuesResponse> response = compare(
            venueIds.subList(0, 2),
            999_999_999L,
            LATITUDE,
            LONGITUDE
        );

        assertEquals(404, status(response));
        assertEquals("sport.not_found", response.capsule().getErrorCode());
    }

    @Test
    @DisplayName("rejects a venue that does not offer the sport")
    void rejectsSportNotOffered() throws Exception {
        final Venue noSport = venueRepository.save(Beans.create(Venue.class, it -> {
            it.setName("No Sport Court");
            it.setAddress("1 Test Street");
            it.setLatitude(LATITUDE);
            it.setLongitude(LONGITUDE);
            it.setTimezone(VenueConstant.REQUEST_TIMEZONE);
        }));
        final MvcResponse<CompareVenuesResponse> response = compare(
            List.of(venueIds.get(0), noSport.getId())
        );

        assertEquals(400, status(response));
        assertEquals("venue.sport_not_offered", response.capsule().getErrorCode());
    }

    @ParameterizedTest(name = "({0}, {1}) -> {2}")
    @CsvSource({ "90, 0, 200", "-90, 0, 200", "90.1, 0, 400", "-90.1, 0, 400", "0, 180, 200",
            "0, -180, 200", "0, 180.1, 400", "0, -180.1, 400", })
    @DisplayName("checks latitude and longitude limits")
    void checksCoordinateLimits(
        final double latitude,
        final double longitude,
        final int expectedStatus
    ) throws Exception {
        assertEquals(
            expectedStatus,
            status(compare(venueIds.subList(0, 2), sportId, latitude, longitude))
        );
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = { "missing venueIds | sportId={sport}&latitude=20&longitude=20",
                "missing sportId | venueIds={a},{b}&latitude=20&longitude=20",
                "missing latitude | venueIds={a},{b}&sportId={sport}&longitude=20",
                "missing longitude | venueIds={a},{b}&sportId={sport}&latitude=20",
                "venue ID of 0 | venueIds={a},0&sportId={sport}&latitude=20&longitude=20",
                "negative venue ID | venueIds={a},-1&sportId={sport}&latitude=20&longitude=20",
                "venue ID not a number | venueIds={a},abc&sportId={sport}&latitude=20&longitude=20",
                "sportId of 0 | venueIds={a},{b}&sportId=0&latitude=20&longitude=20",
                "negative sportId | venueIds={a},{b}&sportId=-1&latitude=20&longitude=20",
                "sportId not a number | venueIds={a},{b}&sportId=abc&latitude=20&longitude=20",
                "latitude not a number | venueIds={a},{b}&sportId={sport}&latitude=abc&longitude=20" })
    @DisplayName("rejects missing or malformed query parameters")
    void rejectsMissingOrMalformedParameters(final String description, final String query)
        throws Exception {
        final String path = "/v1/venues/comparison?" + query.replace(
            "{a}",
            String.valueOf(venueIds.get(0))
        ).replace("{b}", String.valueOf(venueIds.get(1))).replace(
            "{sport}",
            String.valueOf(sportId)
        );
        final MvcResponse<CompareVenuesResponse> response = sendRequest(
            new Route(HttpMethod.GET, path),
            CompareVenuesResponse.class
        );

        assertEquals(400, status(response));
        assertEquals("request.validation_failed", response.capsule().getErrorCode());
    }

    @Test
    @DisplayName("picks the least crowded venue from crowd reports and skips unknown ones")
    void picksLeastCrowded() throws Exception {
        final String apiKey = clientRepository.findAll(Sort.by("id")).getFirst().getApiKey();
        reportCrowd(apiKey, venueIds.get(0), "PACKED");
        reportCrowd(apiKey, venueIds.get(1), "EMPTY");

        final CompareVenuesResponse result = compare(venueIds.subList(0, 3)).capsule().getData();

        assertEquals(List.of(venueIds.get(1), venueIds.get(0)), result.getLeastCrowdedVenueIds());
    }

    private void reportCrowd(final String apiKey, final Long venueId, final String level)
        throws Exception {
        mvc.perform(
            MockMvcRequestBuilders.post("/v1/venues/" + venueId + "/crowd-reports").header(
                "Authorization",
                "Bearer " + apiKey
            ).contentType(MediaType.APPLICATION_JSON).content(
                "{\"externalUserId\":\"tester\",\"crowdLevel\":\"" + level + "\"}"
            )
        );
    }
}
