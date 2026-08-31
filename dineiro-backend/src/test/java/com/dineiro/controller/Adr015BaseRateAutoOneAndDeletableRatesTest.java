package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Review-fix regression — ADR-015 (NFR05.2/5.3, 4.4.1): the base currency's
 * rate is ALWAYS 1 (defined automatically, never null; never settable, never
 * deletable); non-base rates are deletable via DELETE /api/currencies/{code}/rate.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-adr015-rate-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class Adr015BaseRateAutoOneAndDeletableRatesTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void baseCurrencyAlwaysAppearsWithRateOne() throws Exception {
        // Default base is BRL (singleton created on first access): GET /api/currencies
        // must include BRL with rate 1 even though no account/rate was ever defined.
        mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'BRL')].exchangeRateToBase").value("1"));
    }

    @Test
    void settingBaseCurrencyRateIsRefused() throws Exception {
        mockMvc.perform(put("/api/currencies/BRL").contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"5.00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BASE_RATE_FIXED"))
                .andExpect(jsonPath("$.field").value("exchangeRateToBase"));
        // The rate is still 1
        mockMvc.perform(get("/api/currencies"))
                .andExpect(jsonPath("$[?(@.code == 'BRL')].exchangeRateToBase").value("1"));
    }

    @Test
    void nonBaseRateCanBeDeleted() throws Exception {
        mockMvc.perform(put("/api/currencies/EUR").contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"5.20\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/currencies/EUR/rate"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'EUR')].exchangeRateToBase").doesNotExist());
    }

    @Test
    void baseCurrencyRateCannotBeDeleted() throws Exception {
        mockMvc.perform(delete("/api/currencies/BRL/rate"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BASE_RATE_FIXED"));
    }

    @Test
    void deletingUnknownCurrencyRateIs404() throws Exception {
        mockMvc.perform(delete("/api/currencies/XXX/rate"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CURRENCY_NOT_FOUND"));
    }
}
