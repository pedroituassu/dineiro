package com.dineiro.controller;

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
 * S2 DoD — Domain 4.4 rule 2: switching the base to a currency WITHOUT a
 * defined rate is refused with HTTP 400 and the spec's message.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s2-settings-refusal-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class SettingsRefusalTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void switchToUndefinedRateCurrencyIsRefused() throws Exception {
        // ZZZ exists only implicitly (via the switch attempt) with a null rate
        mockMvc.perform(put("/api/settings").contentType(JSON).content("{\"baseCurrency\":\"ZZZ\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Define the rate of currency ZZZ before making it the base currency."))
                .andExpect(jsonPath("$.code").value("BASE_CURRENCY_RATE_NOT_DEFINED"))
                .andExpect(jsonPath("$.field").value("baseCurrency"));

        // Defining the rate then retrying succeeds
        mockMvc.perform(put("/api/currencies/ZZZ").contentType(JSON).content("{\"exchangeRateToBase\":\"2.00\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/settings").contentType(JSON).content("{\"baseCurrency\":\"ZZZ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("ZZZ"));
    }
}
