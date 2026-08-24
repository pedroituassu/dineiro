package com.dineiro.controller;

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
 * S2 DoD — Domain 4.4 rules 1–3: base currency is persistent (ADR-002);
 * switching recalculates all rates new_rate(m) = rate(m) ÷ rate(B');
 * new base rate becomes 1; persisted values stay relative to current base.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s2-settings-switch-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class SettingsBaseSwitchTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void baseCurrencySwitchRecalculatesAllRates() throws Exception {
        // Singleton created on first access with the default base (BRL)
        mockMvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("BRL"));

        // Rates relative to BRL: EUR = 5.20, USD = 1.00
        mockMvc.perform(put("/api/currencies/EUR").contentType(JSON).content("{\"exchangeRateToBase\":\"5.20\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/currencies/USD").contentType(JSON).content("{\"exchangeRateToBase\":\"1.00\"}"))
                .andExpect(status().isOk());

        // Switch base BRL -> USD: new_rate(m) = rate(m) ÷ rate(USD)
        mockMvc.perform(put("/api/settings").contentType(JSON).content("{\"baseCurrency\":\"USD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("USD"));

        mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'USD')].exchangeRateToBase").value("1"))
                .andExpect(jsonPath("$[?(@.code == 'EUR')].exchangeRateToBase").value("5.2"));

        // Settings persist across calls (persistent domain configuration)
        mockMvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("USD"));

        // Switch back USD -> EUR (EUR rate is now 5.2, defined): USD new rate = 1 / 5.2
        mockMvc.perform(put("/api/settings").contentType(JSON).content("{\"baseCurrency\":\"EUR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("EUR"));

        mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'EUR')].exchangeRateToBase").value("1"))
                .andExpect(jsonPath("$[?(@.code == 'USD')].exchangeRateToBase").value("0.1923076923"));
    }

    @Test
    void switchingToSameBaseIsANoOp() throws Exception {
        // Order-independent: read the CURRENT base, then PUT it back (no-op)
        String current = mockMvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String base = current.replaceAll(".*\"baseCurrency\":\"([^\"]+)\".*", "$1");
        mockMvc.perform(put("/api/settings").contentType(JSON)
                        .content("{\"baseCurrency\":\"" + base + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value(base));
    }
}
