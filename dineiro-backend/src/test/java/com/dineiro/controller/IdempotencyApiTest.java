package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.repository.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * S7 DoD — §6 contract conventions: {@code Idempotency-Key} on POST. Resending
 * the same key returns the already-created resource (200) without duplicating.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s7-idempotency-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class IdempotencyApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void resendingSameKeyReturnsTheAlreadyCreatedResourceWithoutDuplicating() throws Exception {
        String body = "{\"name\":\"Idem Account\",\"initialBalance\":\"10.00\",\"currency\":\"BRL\"}";

        String first = mockMvc.perform(post("/api/accounts")
                        .header("Idempotency-Key", "11111111-1111-1111-1111-111111111111")
                        .contentType(JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Idem Account"))
                .andReturn().getResponse().getContentAsString();

        // Resend the SAME key → 200 with the SAME resource
        String replay = mockMvc.perform(post("/api/accounts")
                        .header("Idempotency-Key", "11111111-1111-1111-1111-111111111111")
                        .contentType(JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(replay).isEqualTo(first); // identical payload
        assertThat(accounts.count()).isEqualTo(1); // NO duplicate
    }

    @Test
    void differentKeyCreatesADifferentResource() throws Exception {
        // Distinct keys on distinct payloads both succeed (keys are per (key, path))
        mockMvc.perform(post("/api/accounts").header("Idempotency-Key", "aaaa")
                        .contentType(JSON)
                        .content("{\"name\":\"Idem Two A\",\"initialBalance\":\"1.00\",\"currency\":\"BRL\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/accounts").header("Idempotency-Key", "bbbb")
                        .contentType(JSON)
                        .content("{\"name\":\"Idem Two B\",\"initialBalance\":\"2.00\",\"currency\":\"BRL\"}"))
                .andExpect(status().isCreated());
        assertThat(accounts.count()).isEqualTo(2);
    }

    @Test
    void sameKeyOnDifferentPathIsIndependent() throws Exception {
        mockMvc.perform(post("/api/accounts").header("Idempotency-Key", "same-key")
                        .contentType(JSON)
                        .content("{\"name\":\"Idem Three\",\"initialBalance\":\"1.00\",\"currency\":\"BRL\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/categories").header("Idempotency-Key", "same-key")
                        .contentType(JSON)
                        .content("{\"name\":\"Idem Category\",\"color\":null}"))
                .andExpect(status().isCreated());
        // The second creation is NOT blocked by the account's key (per-path scoping)
        mockMvc.perform(post("/api/categories").header("Idempotency-Key", "same-key")
                        .contentType(JSON)
                        .content("{\"name\":\"Idem Category\",\"color\":null}"))
                .andExpect(status().isOk()); // replay of the CATEGORY creation
        assertThat(accounts.count()).isEqualTo(1);
    }
}
