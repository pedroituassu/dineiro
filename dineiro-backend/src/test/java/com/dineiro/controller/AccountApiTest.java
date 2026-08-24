package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Currency;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CurrencyRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * S2 DoD — FR01 + Domain 4.4 rule 5 + contract conventions (§6):
 * decimal strings, error envelope (400/404/409), pagination envelope,
 * KPI 03 sanity (balance == initial_balance with no transactions).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s2-accounts-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class AccountApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private CurrencyRepository currencyRepository;
    @Autowired
    private tools.jackson.databind.ObjectMapper objectMapper;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void createAccountReturns201WithDecimalStringsAndLocation() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(JSON)
                        .content("{\"name\":\"Inter Bank\",\"initialBalance\":\"150.75\",\"currency\":\"USD\",\"color\":\"#00AA00\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.name").value("Inter Bank"))
                .andExpect(jsonPath("$.balance").value("150.75"))          // decimal string (§6)
                .andExpect(jsonPath("$.initialBalance").value("150.75"))   // decimal string (§6)
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.color").value("#00AA00"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").isString());
    }

    @Test
    void firstUseCreatesCurrencyImplicitlyWithNullRate() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(JSON)
                        .content("{\"name\":\"Euro Wallet\",\"initialBalance\":\"0.00\",\"currency\":\"EUR\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("EUR"));

        // Domain 4.4 rule 5: CURRENCY(EUR, null) row created implicitly.
        // The null rate is OMITTED from the JSON (non_null inclusion, §6 envelope
        // convention) — the EUR entry exists and carries no rate key.
        MvcResult result = mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andReturn();
        tools.jackson.databind.JsonNode root = objectMapper
                .readTree(result.getResponse().getContentAsString());
        tools.jackson.databind.JsonNode eur = java.util.stream.StreamSupport
                .stream(root.spliterator(), false)
                .filter(n -> "EUR".equals(n.get("code").asText()))
                .findFirst()
                .orElseThrow();
        org.assertj.core.api.Assertions.assertThat(eur.has("exchangeRateToBase")).isFalse();
    }

    @Test
    void currencyCodeIsNormalizedToUppercase() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(JSON)
                        .content("{\"name\":\"Lowercase Wallet\",\"initialBalance\":\"1.00\",\"currency\":\"brl\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("BRL"));
    }

    @Test
    void duplicateNameReturns409WithSpecEnvelope() throws Exception {
        String body = "{\"name\":\"Unique Name\",\"initialBalance\":\"10.00\",\"currency\":\"USD\"}";
        mockMvc.perform(post("/api/accounts").contentType(JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/accounts").contentType(JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Account name already exists."))
                .andExpect(jsonPath("$.code").value("DUPLICATE_NAME"))
                .andExpect(jsonPath("$.field").value("name"));
    }

    @Test
    void missingAccountReturns404() throws Exception {
        mockMvc.perform(get("/api/accounts/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Account not found."))
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void validationErrorsReturn400WithField() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(JSON)
                        .content("{\"name\":\"\",\"initialBalance\":\"10.00\",\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").exists());
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/api/accounts").contentType(JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_BODY"));
    }

    @Test
    void listReturnsPaginationEnvelopeAndExcludesInactive() throws Exception {
        String create = "{\"name\":\"Active One\",\"initialBalance\":\"5.00\",\"currency\":\"USD\"}";
        String create2 = "{\"name\":\"Inactive One\",\"initialBalance\":\"7.00\",\"currency\":\"USD\"}";
        MvcResult result1 = mockMvc.perform(post("/api/accounts").contentType(JSON).content(create))
                .andExpect(status().isCreated()).andReturn();
        String id2 = mockMvc.perform(post("/api/accounts").contentType(JSON).content(create2))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id2Value = id2.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        // Deactivate "Inactive One" directly via repository (S6 implements the API for this)
        Account inactive = accountRepository.findById(UUID.fromString(id2Value)).orElseThrow();
        inactive.setActive(false);
        accountRepository.save(inactive);

        mockMvc.perform(get("/api/accounts?page=1&size=20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalItems").isNumber())
                .andExpect(jsonPath("$.totalPages").isNumber())
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.hasItem("Active One")))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Inactive One"))));

        mockMvc.perform(get("/api/accounts?includeInactive=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.hasItems("Active One", "Inactive One")));
    }

    @Test
    void updateInitialBalanceRecalculatesBalanceCache() throws Exception {
        String created = mockMvc.perform(post("/api/accounts")
                        .contentType(JSON)
                        .content("{\"name\":\"Update Me\",\"initialBalance\":\"150.75\",\"currency\":\"USD\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(put("/api/accounts/" + id)
                        .contentType(JSON)
                        .content("{\"name\":\"Update Me\",\"initialBalance\":\"200.00\",\"currency\":\"USD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialBalance").value("200.00"))
                // Domain 4.3 rule 3: initial_balance edit triggers recalc;
                // with zero transactions balance == initial_balance (KPI 03 sanity)
                .andExpect(jsonPath("$.balance").value("200.00"));
    }

    @Test
    void updateWithDuplicateNameReturns409() throws Exception {
        mockMvc.perform(post("/api/accounts").contentType(JSON)
                        .content("{\"name\":\"Update Dupe A\",\"initialBalance\":\"1.00\",\"currency\":\"USD\"}"))
                .andExpect(status().isCreated());
        String second = mockMvc.perform(post("/api/accounts").contentType(JSON)
                        .content("{\"name\":\"Update Dupe B\",\"initialBalance\":\"2.00\",\"currency\":\"USD\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String idB = second.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(put("/api/accounts/" + idB).contentType(JSON)
                        .content("{\"name\":\"Update Dupe A\",\"initialBalance\":\"2.00\",\"currency\":\"USD\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NAME"));
    }

    @Test
    void recalcAuditEndpointReturnsBalancesEqualToInitial() throws Exception {
        mockMvc.perform(post("/api/accounts").contentType(JSON)
                        .content("{\"name\":\"Recalc Target\",\"initialBalance\":\"42.42\",\"currency\":\"EUR\"}"))
                .andExpect(status().isCreated());

        // Domain 4.3 rule 7: audit recalc from zero (placeholder until S3: no transactions yet)
        mockMvc.perform(get("/api/accounts/recalc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recalculated").isNumber())
                .andExpect(jsonPath("$.accounts[*].balance").isNotEmpty());

        Currency eur = currencyRepository.findByCode("EUR").orElseThrow();
        Account target = accountRepository.findByName("Recalc Target").orElseThrow();
        assertThat(target.getBalance()).isEqualByComparingTo(new BigDecimal("42.42"));
        assertThat(eur.getExchangeRateToBase()).isNull(); // implicit creation keeps null rate
    }
}
