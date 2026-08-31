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
 * Review-fix regression — Domain 4.5 (review 4.5.3, ADR-014): the forecast's
 * initial balance is start-date aware: {@code forecast_initial_balance(account)
 * = balance(account, start_date − 1)}. A window starting in the PAST places
 * confirmed transactions on their real dates (not baked into day 1); a window
 * starting in the FUTURE includes confirmed transactions dated before start.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-domain45-start-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Domain45StartDateInitialBalanceTest {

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

    private java.util.UUID wallet; // BRL, initial 1000.00, rate 1
    private java.util.UUID catId;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("StartWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("StartWallet", new BigDecimal("1000.00"), brl, null))).getId();
        catId = categories.findByName("StartCat").orElseGet(() -> categories.saveAndFlush(
                new Category("StartCat", null))).getId();
    }

    @Test
    void pastWindowPlacesTransactionsOnTheirRealDates() throws Exception {
        Account b = accounts.findById(wallet).orElseThrow();
        // Expense of 100 dated 3 days ago (confirmed; in the balance cache already)
        transactions.saveAndFlush(new Transaction(new BigDecimal("100.00"), TransactionType.EXPENSE,
                today.minusDays(3), "BRL", null, "Store", b, null,
                categories.findById(catId).orElseThrow(), null, true));

        // Window starting 5 days ago: the expense appears on its real date (day −3),
        // NOT baked into the initial balance of day −5.
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.minusDays(5).toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].date").value(today.minusDays(5).toString()))
                .andExpect(jsonPath("$.points[0].totalBalance").value("1000"))   // day −5: before the expense
                .andExpect(jsonPath("$.points[?(@.date == '" + today.minusDays(3) + "')].totalBalance").value("900"))
                .andExpect(jsonPath("$.points[?(@.date == '" + today.minusDays(2) + "')].totalBalance").value("900"));
    }

    @Test
    void futureWindowIncludesConfirmedTransactionsBeforeStart() throws Exception {
        Account b = accounts.findById(wallet).orElseThrow();
        // Confirmed transaction dated tomorrow (future-dated; NOT in the balance cache)
        transactions.saveAndFlush(new Transaction(new BigDecimal("200.00"), TransactionType.EXPENSE,
                today.plusDays(1), "BRL", null, "Store", b, null,
                categories.findById(catId).orElseThrow(), null, true));

        // Window starting in 3 days: the initial balance must be balance(start − 1),
        // i.e. it includes the confirmed transaction dated start − 2 = today + 1 → 800.
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.plusDays(3).toString())
                        .param("endDate", today.plusDays(5).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].totalBalance").value("800"))
                .andExpect(jsonPath("$.points[2].totalBalance").value("800"));
    }

    @Test
    void startTodayEqualsCurrentBalanceCache() throws Exception {
        Account b = accounts.findById(wallet).orElseThrow();
        transactions.saveAndFlush(new Transaction(new BigDecimal("250.00"), TransactionType.EXPENSE,
                today, "BRL", null, "Store", b, null,
                categories.findById(catId).orElseThrow(), null, true));

        // start = today → initial = balance(today − 1) + today's impact = cache (KPI 02)
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].totalBalance").value("750"));
    }
}
