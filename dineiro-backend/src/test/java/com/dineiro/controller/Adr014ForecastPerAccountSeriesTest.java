package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Review-fix regression — ADR-014 (FR07.4): the forecast response exposes one
 * per-account series (accountId/name/color/currency + per-day balance), aligned
 * to the same dates as {@code points}; {@code points[].totalBalance} is kept
 * (combined line).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-adr014-series-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Adr014ForecastPerAccountSeriesTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private TransactionRepository transactions;

    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        accounts.findByName("Green").orElseGet(() -> accounts.saveAndFlush(
                new Account("Green", new BigDecimal("1000.00"), brl, "#00FF00")));
        accounts.findByName("Blue").orElseGet(() -> accounts.saveAndFlush(
                new Account("Blue", new BigDecimal("500.00"), brl, "#0000FF")));
        categories.findByName("SeriesCat").orElseGet(() -> categories.saveAndFlush(
                new Category("SeriesCat", null)));
    }

    @Test
    void seriesExposePerAccountBalancesAlignedWithTotal() throws Exception {
        Account green = accounts.findByName("Green").orElseThrow();
        Account blue = accounts.findByName("Blue").orElseThrow();
        // Expense of 100 from Green dated tomorrow (day impact on day 1 of the window)
        transactions.saveAndFlush(new Transaction(new BigDecimal("100.00"), TransactionType.EXPENSE,
                today.plusDays(1), "BRL", null, "Store", green, null,
                categories.findByName("SeriesCat").orElseThrow(), null, true));

        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusDays(2).toString()))
                .andExpect(status().isOk())
                // combined line (backward compatible) + per-account series present
                .andExpect(jsonPath("$.points.length()").value(3))
                .andExpect(jsonPath("$.series.length()").value(2))
                .andExpect(jsonPath("$.series[?(@.name == 'Green')].color").value("#00FF00"))
                .andExpect(jsonPath("$.series[?(@.name == 'Green')].currency").value("BRL"))
                .andExpect(jsonPath("$.series[?(@.name == 'Green')].points[0].balance").value("1000"))
                .andExpect(jsonPath("$.series[?(@.name == 'Green')].points[1].balance").value("900"))
                .andExpect(jsonPath("$.series[?(@.name == 'Blue')].points[0].balance").value("500"))
                // totals: day0 1500; day1 1400; day2 1400
                .andExpect(jsonPath("$.points[0].totalBalance").value("1500"))
                .andExpect(jsonPath("$.points[1].totalBalance").value("1400"))
                .andExpect(jsonPath("$.points[2].totalBalance").value("1400"))
                // series dates aligned with points dates
                .andExpect(jsonPath("$.series[0].points[0].date").value(today.toString()))
                .andExpect(jsonPath("$.series[0].points[2].date").value(today.plusDays(2).toString()));
    }
}
