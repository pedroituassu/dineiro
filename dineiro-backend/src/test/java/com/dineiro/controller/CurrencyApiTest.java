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
 * S2 DoD — Domain 4.4: exchange rate belongs to the currency (ADR-002);
 * implicit currency creation on first use (rule 5); decimal-string rates (§6).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s2-currencies-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class CurrencyApiTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void setRatePersistsAsDecimalString() throws Exception {
        mockMvc.perform(put("/api/currencies/EUR")
                        .contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"5.20\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("EUR"))
                .andExpect(jsonPath("$.exchangeRateToBase").value("5.20"))
                .andExpect(jsonPath("$.updatedAt").isString());

        mockMvc.perform(get("/api/currencies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'EUR')].exchangeRateToBase").value("5.20"));
    }

    @Test
    void setRateImplicitlyCreatesCurrency() throws Exception {
        // Rule 5: PUT on an unknown code creates the CURRENCY row
        mockMvc.perform(put("/api/currencies/JPY")
                        .contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"0.005\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("JPY"))
                .andExpect(jsonPath("$.exchangeRateToBase").value("0.005"));
    }

    @Test
    void setRateRejectsNonPositiveValues() throws Exception {
        mockMvc.perform(put("/api/currencies/GBP")
                        .contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"0\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EXCHANGE_RATE"))
                .andExpect(jsonPath("$.field").value("exchangeRateToBase"));

        mockMvc.perform(put("/api/currencies/GBP")
                        .contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"-1.5\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EXCHANGE_RATE"));
    }

    @Test
    void malformedRateStringReturns400() throws Exception {
        mockMvc.perform(put("/api/currencies/CHF")
                        .contentType(JSON)
                        .content("{\"exchangeRateToBase\":\"not-a-number\"}"))
                .andExpect(status().isBadRequest());
    }
}
