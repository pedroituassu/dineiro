package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * S7 DoD — §6 contract audit: the generated OpenAPI document (springdoc,
 * ex-NFR04 / ADR-008) must cover EVERY endpoint of the §6 table, and the
 * documented response codes must include the spec's statuses.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s7-contract-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ContractConformanceTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    /** §6 endpoint table: path → set of HTTP methods. */
    private static final Map<String, Set<String>> SPEC_ENDPOINTS = Map.ofEntries(
            Map.entry("/api/accounts", Set.of("post", "get")),
            Map.entry("/api/accounts/{id}", Set.of("get", "put", "delete")),
            Map.entry("/api/accounts/recalc", Set.of("get")),
            Map.entry("/api/categories", Set.of("post", "get")),
            Map.entry("/api/categories/{id}", Set.of("put", "delete")),
            Map.entry("/api/counterparties", Set.of("post", "get")),
            Map.entry("/api/counterparties/{id}", Set.of("put", "delete")),
            Map.entry("/api/transactions", Set.of("post", "get")),
            Map.entry("/api/transactions/{id}", Set.of("get", "put", "delete")),
            Map.entry("/api/recurring-templates", Set.of("post", "get")),
            Map.entry("/api/recurring-templates/{id}", Set.of("put", "delete")),
            Map.entry("/api/recurring-templates/{id}/confirm", Set.of("post")),
            Map.entry("/api/forecast", Set.of("get")),
            Map.entry("/api/currencies", Set.of("get")),
            Map.entry("/api/currencies/{code}", Set.of("put")),
            Map.entry("/api/currencies/{code}/rate", Set.of("delete")), // ADR-015
            Map.entry("/api/settings", Set.of("get", "put")));

    @Test
    void openApiCoversEverySection6Endpoint() throws Exception {
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/v3/api-docs"))
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(root.get("openapi").asText()).startsWith("3.");

        JsonNode paths = root.get("paths");
        List<String> missing = SPEC_ENDPOINTS.entrySet().stream()
                .filter(e -> !paths.has(e.getKey()))
                .map(Map.Entry::getKey)
                .toList();
        assertThat(missing).as("§6 endpoints missing from the OpenAPI document").isEmpty();

        for (Map.Entry<String, Set<String>> entry : SPEC_ENDPOINTS.entrySet()) {
            JsonNode node = paths.get(entry.getKey());
            for (String method : entry.getValue()) {
                assertThat(node.has(method))
                        .as("§6 endpoint %s %s must exist in OpenAPI", method.toUpperCase(), entry.getKey())
                        .isTrue();
            }
        }
    }

    @Test
    void section6ErrorResponsesAreDocumented() throws Exception {
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/v3/api-docs"))
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode postTransactions = root.path("paths").path("/api/transactions").path("post");
        assertThat(postTransactions.path("responses").has("201")).isTrue(); // created
        assertThat(postTransactions.path("responses").has("400")).isTrue(); // validation
        assertThat(postTransactions.path("responses").has("404")).isTrue(); // missing refs
    }
}
