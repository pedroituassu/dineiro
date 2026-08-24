package com.dineiro.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * S0 DoD — security filter toggle (§8.5, FR08): with {@code app.security.enabled=false}
 * (local profile) every route is allowed without a token.
 */
@SpringBootTest(properties = {
        "app.security.enabled=false",
        "spring.datasource.url=jdbc:sqlite:build/s0-security-disabled-test.db?foreign_keys=on"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class SecurityFilterDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void localProfileAllowsAllRoutesWithoutToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
