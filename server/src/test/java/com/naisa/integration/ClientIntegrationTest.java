package com.naisa.integration;

import java.util.UUID;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import com.naisa.controller.v1.ClientController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Tests API key issuance and the public health endpoint.
 *
 * @author James Chen, Codex, Andrew Hsu, Codex
 */
@Order(50)
class ClientIntegrationTest extends IntegrationTest {
    /**
     * Creates a client with {@code POST /v1/clients} and verifies that the endpoint returns HTTP
     * 201.
     *
     * @return the newly issued API key
     * @author James Chen
     */
    protected String getApiKey() throws Exception {
        final MvcResult issueResult = mvc.perform(MockMvcRequestBuilders.post("/v1/clients"))
            .andExpect(MockMvcResultMatchers.status().isCreated()).andReturn();
        final String content = issueResult.getResponse().getContentAsString();
        return jsonMapper.readTree(content).path("data").path("apiKey").asString();
    }

    /**
     * Checks the format of the generated key returned by PostgreSQL through the API.
     *
     * @author Andrew Hsu, Codex
     */
    @Test
    void issuedApiKeyIsAUuid() throws Exception {
        final String apiKey = getApiKey();
        assertThat(UUID.fromString(apiKey).toString()).isEqualTo(apiKey);
    }

    /**
     * Verifies that a client can retrieve a seeded venue using its newly issued API key.
     * 
     * @author James Chen, Codex
     */
    @Test
    void issuedApiKeyAuthorizesProtectedRequest() throws Exception {
        final String apiKey = getApiKey();
        mvc.perform(
            MockMvcRequestBuilders.get("/v1/venues/1").header("Authorization", "Bearer " + apiKey)
        ).andExpect(MockMvcResultMatchers.status().isOk());
    }

    /**
     * Verifies that two calls to {@code POST /v1/clients} issue distinct API keys.
     * 
     * @author James Chen, Codex
     */
    @Test
    void separateClientsReceiveDistinctApiKeys() throws Exception {
        final String firstApiKey = getApiKey();
        final String secondApiKey = getApiKey();
        assertNotEquals(firstApiKey, secondApiKey);
    }

    /**
     * Checks controller registration with key issuance switched off in an isolated context.
     *
     * @author Andrew Hsu, Codex
     */
    @Test
    void disabledKeyIssuanceDoesNotRegisterController() {
        new ApplicationContextRunner().withUserConfiguration(ClientController.class)
            .withPropertyValues("api.issue-keys.on=false").run(
                context -> assertThat(context).doesNotHaveBean(ClientController.class)
            );
    }

    /**
     * Checks that a caller without an API key can probe the service.
     *
     * @author Andrew Hsu, Codex
     */
    @Test
    void healthReturnsNoContentWithoutAuthorization() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/v1/health")).andExpect(
            MockMvcResultMatchers.status().isNoContent()
        );
    }
}
