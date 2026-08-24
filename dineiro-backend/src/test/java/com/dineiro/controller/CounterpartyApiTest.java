package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Counterparty;
import com.dineiro.repository.CounterpartyRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * S4 DoD — FR02 + Domain 4.8 + ADR-006/009: counterparty CRUD with NO
 * INTERNAL/EXTERNAL type; list honors includeInactive (ADR-009); saved
 * counterparty selection fills counterparty_id + free text (Domain 4.1).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s4-counterparty-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class CounterpartyApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CounterpartyRepository counterparties;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @BeforeEach
    void setUp() {
        if (counterparties.findByName("XP Company").isEmpty()) {
            counterparties.saveAndFlush(new Counterparty("XP Company"));
        }
    }

    @Test
    void createListAndUpdateCounterpartyWithoutTypeField() throws Exception {
        mockMvc.perform(post("/api/counterparties").contentType(JSON)
                        .content("{\"name\":\"Acme Inc.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Acme Inc."))
                .andExpect(jsonPath("$.active").value(true))
                // ADR-006: NO INTERNAL/EXTERNAL type field
                .andExpect(jsonPath("$.type").doesNotExist());

        mockMvc.perform(get("/api/counterparties"))
                .andExpect(jsonPath("$[?(@.name == 'Acme Inc.')]").exists());

        String created = mockMvc.perform(post("/api/counterparties").contentType(JSON)
                        .content("{\"name\":\"Old Name\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(put("/api/counterparties/" + id).contentType(JSON)
                        .content("{\"name\":\"New Name\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New Name"));
    }

    @Test
    void duplicateCounterpartyNameReturns409() throws Exception {
        mockMvc.perform(post("/api/counterparties").contentType(JSON)
                        .content("{\"name\":\"Market\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/counterparties").contentType(JSON)
                        .content("{\"name\":\"Market\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NAME"));
    }

    @Test
    void listHonorsIncludeInactive() throws Exception {
        // Deactivate "XP Company" directly (the logical-delete API lands in S6)
        Counterparty xp = counterparties.findByName("XP Company").orElseThrow();
        xp.setActive(false);
        counterparties.saveAndFlush(xp);

        mockMvc.perform(get("/api/counterparties"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'XP Company')]").doesNotExist());

        mockMvc.perform(get("/api/counterparties?includeInactive=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'XP Company')]").exists())
                .andExpect(jsonPath("$[?(@.name == 'XP Company')].active").value(false));
    }

    @Test
    void missingCounterpartyReturns404() throws Exception {
        // The spec exposes no GET-by-id for counterparties; PUT on a missing id -> 404
        mockMvc.perform(put("/api/counterparties/" + UUID.randomUUID()).contentType(JSON)
                        .content("{\"name\":\"Any\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COUNTERPARTY_NOT_FOUND"));
    }
}
