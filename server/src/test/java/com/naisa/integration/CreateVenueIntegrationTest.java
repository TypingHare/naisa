package com.naisa.integration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import com.naisa.common.Capsule;
import com.naisa.model.entity.Client;
import com.naisa.model.entity.Venue;
import com.naisa.model.vo.ResourceIdResponse;
import com.naisa.model.vo.VenueResponse;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Integration tests for creating venues via {@code POST /v1/venues} (Operation 8).
 *
 * @author Vincent Lai, Gemini
 */
@Order(1200)
@Transactional
class CreateVenueIntegrationTest extends IntegrationTest {
    private static final Route CREATE_VENUE = new Route(HttpMethod.POST, "/v1/venues");
    private static final String VALIDATION_ERROR = "request.validation_failed";
    private static final String INVALID_TIMEZONE = "venue.invalid_timezone";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private EntityManager entityManager;

    private Client clientA;
    private Client clientB;
    private String apiKeyA;
    private String apiKeyB;

    @BeforeEach
    void loadClients() {
        final List<Client> clients = clientRepository.findAll(Sort.by("id"));
        clientA = clients.get(0);
        clientB = clients.get(1);
        apiKeyA = clientA.getApiKey();
        apiKeyB = clientB.getApiKey();
    }

    private static Map<String, Object> validVenueBody() {
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "Riverside Court");
        body.put("address", "1 Riverside Drive, New York, NY");
        body.put("latitude", 40.812345);
        body.put("longitude", -73.961234);
        body.put("timezone", "America/New_York");
        return body;
    }

    private long createVenue(final String apiKey, final Map<String, Object> body) throws Exception {
        final MvcResponse<ResourceIdResponse> response = sendRequest(
            CREATE_VENUE,
            apiKey,
            body,
            ResourceIdResponse.class
        );
        assertEquals(HttpStatus.CREATED.value(), response.mvcResult().getResponse().getStatus());
        final Capsule<ResourceIdResponse> capsule = response.capsule();
        assertEquals("Venue created.", capsule.getMessage());
        assertNull(capsule.getErrorCode());
        final long id = capsule.getData().getId();
        assertThat(id).isPositive();
        return id;
    }

    private Venue reloadVenue(final long id) {
        entityManager.flush();
        entityManager.clear();
        return venueRepository.findById(id).orElseThrow();
    }

    @Test
    @DisplayName("creates normalized venue attributed to authenticated client and retrievable")
    void createsVenueWithNormalizedFieldsAndClientAttribution() throws Exception {
        final Map<String, Object> body = validVenueBody();
        body.put("name", "  Riverside Court  ");
        body.put("address", "  1 Riverside Drive  ");
        body.put("timezone", "  America/New_York  ");

        final long createdId = createVenue(apiKeyA, body);
        final Venue saved = reloadVenue(createdId);
        assertEquals("Riverside Court", saved.getName());
        assertEquals("1 Riverside Drive", saved.getAddress());
        assertEquals(40.812345, saved.getLatitude(), 1e-9);
        assertEquals(-73.961234, saved.getLongitude(), 1e-9);
        assertEquals("America/New_York", saved.getTimezone());
        assertEquals(clientA.getId(), saved.getCreatedByClient().getId());
        assertNotNull(saved.getCreatedAt());

        final MvcResponse<VenueResponse> getResponse = sendRequest(
            new Route(HttpMethod.GET, "/v1/venues/" + createdId),
            apiKeyA,
            null,
            VenueResponse.class
        );
        assertEquals(HttpStatus.OK.value(), getResponse.mvcResult().getResponse().getStatus());
        final VenueResponse fetched = getResponse.capsule().getData();
        assertEquals(createdId, fetched.getVenueId());
        assertEquals("Riverside Court", fetched.getName());
        assertThat(fetched.getSports()).isEmpty();
        assertThat(fetched.getOpeningIntervals()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validBoundaries")
    @DisplayName("accepts valid field boundaries")
    void acceptsValidBoundary(final String label, final String field, final Object value)
        throws Exception {
        final Map<String, Object> body = validVenueBody();
        body.put(field, value);

        final long createdId = createVenue(apiKeyA, body);
        final Venue saved = reloadVenue(createdId);
        assertEquals(String.valueOf(body.get("name")).strip(), saved.getName());
        assertEquals(String.valueOf(body.get("address")).strip(), saved.getAddress());
        assertEquals(((Number) body.get("latitude")).doubleValue(), saved.getLatitude(), 1e-9);
        assertEquals(((Number) body.get("longitude")).doubleValue(), saved.getLongitude(), 1e-9);
        assertEquals(String.valueOf(body.get("timezone")).strip(), saved.getTimezone());
    }

    static Stream<Arguments> validBoundaries() {
        return Stream.of(
            Arguments.of("name length 1", "name", "A"),
            Arguments.of("name length 255", "name", "N".repeat(255)),
            Arguments.of("address length 1", "address", "1"),
            Arguments.of("address length 255", "address", "S".repeat(255)),
            Arguments.of("latitude -90", "latitude", -90.0),
            Arguments.of("latitude 0", "latitude", 0.0),
            Arguments.of("latitude 90", "latitude", 90.0),
            Arguments.of("longitude -180", "longitude", -180.0),
            Arguments.of("longitude 0", "longitude", 0.0),
            Arguments.of("longitude 180", "longitude", 180.0),
            Arguments.of("timezone UTC", "timezone", "UTC")
        );
    }

    @Test
    @DisplayName("repeated payloads create distinct venues attributed to each client")
    void repeatedPayloadsCreateDistinctVenuesAttributedPerClient() throws Exception {
        final Map<String, Object> body = validVenueBody();
        final long firstId = createVenue(apiKeyA, body);
        final long secondId = createVenue(apiKeyB, body);

        assertNotEquals(firstId, secondId);
        assertEquals(clientA.getId(), reloadVenue(firstId).getCreatedByClient().getId());
        assertEquals(clientB.getId(), reloadVenue(secondId).getCreatedByClient().getId());
    }

    @ParameterizedTest(name = "missing {0}")
    @ValueSource(strings = { "name", "address", "latitude", "longitude", "timezone" })
    @DisplayName("rejects missing required fields without persisting")
    void rejectsMissingRequiredField(final String field) throws Exception {
        final long beforeCount = venueRepository.count();
        final Map<String, Object> body = validVenueBody();
        body.remove(field);

        final MvcResponse<Void> response = sendRequest(CREATE_VENUE, apiKeyA, body, Void.class);
        assertErrorResponse(response, HttpStatus.BAD_REQUEST, VALIDATION_ERROR);
        assertEquals(beforeCount, venueRepository.count());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFieldValues")
    @DisplayName("rejects invalid fields and unknown timezones without persisting")
    void rejectsInvalidFieldValue(
        final String label,
        final String field,
        final Object value,
        final String expectedErrorCode
    ) throws Exception {
        final long beforeCount = venueRepository.count();
        final Map<String, Object> body = validVenueBody();
        body.put(field, value);

        final MvcResponse<Void> response = sendRequest(CREATE_VENUE, apiKeyA, body, Void.class);
        assertErrorResponse(response, HttpStatus.BAD_REQUEST, expectedErrorCode);
        assertEquals(beforeCount, venueRepository.count());
    }

    static Stream<Arguments> invalidFieldValues() {
        return Stream.of(
            Arguments.of("null name", "name", null, VALIDATION_ERROR),
            Arguments.of("empty name", "name", "", VALIDATION_ERROR),
            Arguments.of("blank name", "name", "   ", VALIDATION_ERROR),
            Arguments.of("name length 256", "name", "N".repeat(256), VALIDATION_ERROR),
            Arguments.of("null address", "address", null, VALIDATION_ERROR),
            Arguments.of("empty address", "address", "", VALIDATION_ERROR),
            Arguments.of("blank address", "address", "   ", VALIDATION_ERROR),
            Arguments.of("address length 256", "address", "S".repeat(256), VALIDATION_ERROR),
            Arguments.of("null latitude", "latitude", null, VALIDATION_ERROR),
            Arguments.of("latitude below -90", "latitude", -90.0001, VALIDATION_ERROR),
            Arguments.of("latitude above 90", "latitude", 90.0001, VALIDATION_ERROR),
            Arguments.of("null longitude", "longitude", null, VALIDATION_ERROR),
            Arguments.of("longitude below -180", "longitude", -180.0001, VALIDATION_ERROR),
            Arguments.of("longitude above 180", "longitude", 180.0001, VALIDATION_ERROR),
            Arguments.of("null timezone", "timezone", null, VALIDATION_ERROR),
            Arguments.of("empty timezone", "timezone", "", VALIDATION_ERROR),
            Arguments.of("blank timezone", "timezone", "   ", VALIDATION_ERROR),
            Arguments.of("timezone length 33", "timezone", "Z".repeat(33), VALIDATION_ERROR),
            Arguments.of("unrecognized timezone", "timezone", "Mars/Olympus", INVALID_TIMEZONE),
            Arguments.of("lowercase timezone", "timezone", "america/new_york", INVALID_TIMEZONE),
            Arguments.of("fixed-offset timezone", "timezone", "+02:00", INVALID_TIMEZONE)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableBodies")
    @DisplayName("rejects missing or unreadable JSON bodies")
    void rejectsUnreadableBody(final String label, final String rawBody) throws Exception {
        final long beforeCount = venueRepository.count();
        final MvcResponse<Void> response = sendRequest(CREATE_VENUE, apiKeyA, rawBody, Void.class);

        assertErrorResponse(response, HttpStatus.BAD_REQUEST, "request.invalid_body");
        assertEquals(beforeCount, venueRepository.count());
    }

    static Stream<Arguments> unreadableBodies() {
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
