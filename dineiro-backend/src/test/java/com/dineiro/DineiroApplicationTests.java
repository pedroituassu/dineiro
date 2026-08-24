package com.dineiro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * S0 DoD (IMPLEMENTATION-PLAN.md S0 — §8.1, §8.3, §8.4, §8.5, KPI 04; ADR-001, ADR-008):
 * context loads on the local profile, Flyway baseline applies, and
 * /swagger-ui.html responds.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s0-context-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class DineiroApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void contextLoadsAndFlywayBaselineApplies() {
        Integer markers = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_meta", Integer.class);
        assertThat(markers).isEqualTo(1);
    }

    @Test
    void swaggerUiResponds() throws Exception {
        // ex-NFR04 / ADR-008: Swagger UI served at /swagger-ui.html (redirect) and /swagger-ui/index.html
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value("3.1.0"));
    }

    @Test
    void actuatorFreeHealthCheckViaApiDocs() throws Exception {
        // Local profile: no authentication required (§8.5) — plain GET succeeds
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }
}
