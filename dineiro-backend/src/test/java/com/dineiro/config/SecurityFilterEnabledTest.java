package com.dineiro.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * S0 DoD — security filter toggle (§8.5, FR08): with {@code app.security.enabled=true}
 * (prod profile) routes require a Bearer token; the MVP validation is a stub that
 * accepts any non-blank token.
 */
@SpringBootTest(properties = {
        "app.security.enabled=true",
        "spring.datasource.url=jdbc:sqlite:build/s0-security-enabled-test.db?foreign_keys=on"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class SecurityFilterEnabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void prodProfileRejectsMissingToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Missing or invalid Authorization token."))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void prodProfileAcceptsAnyBearerTokenStub() throws Exception {
        mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer any-token"))
                .andExpect(status().isOk());
    }
}
