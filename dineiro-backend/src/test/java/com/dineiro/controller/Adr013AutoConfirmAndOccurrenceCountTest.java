package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import java.math.BigDecimal;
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
 * Review-fix regression — ADR-013 (FR05.4/5.5): {@code autoConfirm} defaults to
 * TRUE when omitted (implied automatic confirmation), and {@code occurrenceCount}
 * expresses the quantity-first duration ("12 months"); when both the count and
 * an exact end date are set, the limit that comes first applies (Domain 4.6 rule 3).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-adr013-template-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Adr013AutoConfirmAndOccurrenceCountTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private RecurringTemplateRepository templates;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID wallet;
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("ACWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("ACWallet", new BigDecimal("1000.00"), brl, null))).getId();
        catId = categories.findByName("ACCat").orElseGet(() -> categories.saveAndFlush(
                new Category("ACCat", null))).getId();
    }

    private String body(String start, String end, Integer count) {
        StringBuilder sb = new StringBuilder("{\"type\":\"EXPENSE\",\"value\":\"10.00\"")
                .append(",\"startDate\":\"").append(start).append("\"");
        if (end != null) {
            sb.append(",\"endDate\":\"").append(end).append("\"");
        }
        if (count != null) {
            sb.append(",\"occurrenceCount\":").append(count);
        }
        sb.append(",\"interval\":\"MONTHLY\",\"categoryId\":\"").append(catId)
                .append("\",\"sourceAccountId\":\"").append(wallet)
                .append("\",\"destinationCustom\":\"Store\"}");
        return sb.toString();
    }

    @Test
    void autoConfirmDefaultsToTrueWhenOmitted() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.autoConfirm").value(true));
    }

    @Test
    void explicitAutoConfirmFalseStillRespected() throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", null, null).replace("\"interval\"", "\"autoConfirm\":false,\"interval\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.autoConfirm").value(false))
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        assertThat(templates.findById(UUID.fromString(id)).orElseThrow().isAutoConfirm()).isFalse();
    }

    @Test
    void occurrenceCountLimitsGeneration() throws Exception {
        // "12 months" starting 2025-01-01 → exactly 12 occurrences (01/01 … 12/01)
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", null, 12)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurrenceCount").value(12))
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(get("/api/recurring-templates/" + id + "/occurrences")
                        .param("startDate", "2025-01-01")
                        .param("endDate", "2030-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occurrences.length()").value(12))
                .andExpect(jsonPath("$.occurrences[0]").value("2025-01-01"))
                .andExpect(jsonPath("$.occurrences[11]").value("2025-12-01"));
    }

    @Test
    void earliestLimitWinsWhenCountAndEndDateBothSet() throws Exception {
        // count = 3 (limit at 03/01) vs endDate 2025-06-15 (limit at 06/14): count wins
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", "2025-06-15", 3)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(get("/api/recurring-templates/" + id + "/occurrences")
                        .param("startDate", "2025-01-01")
                        .param("endDate", "2025-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occurrences.length()").value(3));

        // count = 99 (never the limit) vs endDate 2025-03-10 (limit at 03/09): end date wins
        String created2 = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", "2025-03-10", 99)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id2 = created2.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        mockMvc.perform(get("/api/recurring-templates/" + id2 + "/occurrences")
                        .param("startDate", "2025-01-01")
                        .param("endDate", "2025-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occurrences.length()").value(3)) // 01/01, 02/01, 03/01 (03/10 exclusive)
                .andExpect(jsonPath("$.occurrences[2]").value("2025-03-01"));
    }

    @Test
    void nonPositiveOccurrenceCountRefused() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("2025-01-01", null, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OCCURRENCE_COUNT"));
    }
}
