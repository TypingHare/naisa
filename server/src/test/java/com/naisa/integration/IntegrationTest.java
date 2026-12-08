package com.naisa.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.naisa.common.Capsule;
import com.naisa.interceptor.LoggingInterceptor;
import com.naisa.model.entity.Client;
import com.naisa.repository.ClientRepository;
import com.naisa.util.MvcResponse;
import com.naisa.util.Route;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Base class for API integration tests that use {@link MockMvc} with the Spring test profile.
 *
 * @author James Chen, Vincent Lai, Gemini
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
abstract class IntegrationTest {
    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    private LoggingInterceptor loggingInterceptor;

    @Autowired
    private ClientRepository clientRepository;

    private String testApiKey;

    /**
     * Disables request and response logging in {@link LoggingInterceptor} before each test.
     *
     * @author James Chen
     */
    @BeforeEach
    void disableRequestAndResultLogging() {
        loggingInterceptor.setLogRequestAndResult(false);
    }

    /**
     * Loads the API key for the seeded client with ID 1 before each test.
     *
     * @author James Chen
     */
    @BeforeEach
    void setTestApiKey() {
        final Client client = clientRepository.findById(1L).orElseThrow(
            () -> new RuntimeException("Test database does not have a client of ID 1.")
        );

        testApiKey = client.getApiKey();
    }

    /**
     * Sends a request using the seeded client's bearer token. Use {@link MvcResponse#mvcResult()}
     * to inspect the HTTP status and headers, and {@link MvcResponse#capsule()} to read the parsed
     * response body. If the body omits {@code data}, the capsule's data is {@code null}.
     *
     * @param <T>      type of the response's {@code data} field
     * @param route    HTTP method and path to request
     * @param dataType class used to deserialize the {@code data} field
     * @return the raw MockMvc result and the typed capsule for the same request
     * @throws Exception if the request fails to execute or the response cannot be deserialized
     * @author James Chen
     */
    protected <T> MvcResponse<T> sendRequest(final Route route, final Class<T> dataType)
        throws Exception {
        return sendRequest(route, testApiKey, null, dataType);
    }

    /**
     * Sends an HTTP request using the given bearer token and optional JSON body. Raw strings are
     * sent as-is; other non-null objects are serialized with {@link #jsonMapper}.
     *
     * @param <T>      type of the response's {@code data} field
     * @param route    HTTP method and path to request
     * @param apiKey   bearer token sent in the {@code Authorization} header
     * @param body     optional request body (raw JSON string or serializable object), or
     *                 {@code null}
     * @param dataType class used to deserialize the {@code data} field
     * @return the raw MockMvc result and the typed capsule for the same request
     * @throws Exception if the request fails to execute or the response cannot be deserialized
     * @author James Chen, Vincent Lai, Gemini
     */
    protected <T> MvcResponse<T> sendRequest(
        final Route route,
        final String apiKey,
        final Object body,
        final Class<T> dataType
    ) throws Exception {
        final MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(
            route.method(),
            route.path()
        ).header("Authorization", "Bearer " + apiKey);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(
                body instanceof String text ? text : jsonMapper.writeValueAsString(body)
            );
        }

        final MvcResult mvcResult = mvc.perform(request).andReturn();
        final String content = mvcResult.getResponse().getContentAsString();
        final JsonNode jsonNode = jsonMapper.readTree(content);
        final String message = jsonNode.path("message").asString(null);
        final String errorCode = jsonNode.path("errorCode").asString(null);
        final JsonNode dataNode = jsonNode.get("data");
        final T data = dataNode == null || dataNode.isNull() || dataType == Void.class ? null
            : jsonMapper.treeToValue(dataNode, dataType);

        return new MvcResponse<>(mvcResult, new Capsule<>(message, data, errorCode));
    }

    /**
     * Asserts that an API response matches the expected error status, error code, null data, and a
     * non-blank message.
     *
     * @param response          parsed response returned by {@link #sendRequest}
     * @param expectedStatus    expected HTTP status code
     * @param expectedErrorCode expected {@code errorCode} in the response body
     * @author Vincent Lai, Gemini
     */
    protected void assertErrorResponse(
        final MvcResponse<?> response,
        final HttpStatus expectedStatus,
        final String expectedErrorCode
    ) {
        assertEquals(expectedStatus.value(), response.mvcResult().getResponse().getStatus());
        final Capsule<?> capsule = response.capsule();
        assertEquals(expectedErrorCode, capsule.getErrorCode());
        assertNull(capsule.getData());
        assertThat(capsule.getMessage()).isNotBlank();
    }
}
