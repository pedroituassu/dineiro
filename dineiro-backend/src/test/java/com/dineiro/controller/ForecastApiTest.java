package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * S5 DoD — Domain 4.5 forecast invariants: INCLUSIVE [start, end], idempotent &
 * side-effect-free, d=today matches the real consolidated balance (KPI 02
 * sanity), MISSING_EXCHANGE_RATE warning with 1:1 fallback, transfers net-zero
 * per day, in-memory template instances, confirm/skip simulation is display-only.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s5-forecast-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class ForecastApiTest {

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
    @Autowired
    private SkippedOccurrenceRepository skipped;
    @Autowired
    private com.dineiro.service.BalanceRecalculationService balanceRecalculation;
    @Autowired
    private TransactionRepository transactions;

    private UUID walletB;  // BRL, initial 1000.00, rate 1.00
    private UUID walletU;  // USD, initial 0.00, rate 5.20
    private UUID walletE;  // EUR, initial 500.00, NO rate
    private UUID catId;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        Currency usd = currencies.findByCode("USD").orElseGet(() -> new Currency("USD"));
        usd.setExchangeRateToBase(new BigDecimal("5.20"));
        currencies.saveAndFlush(usd);
        Currency eur = currencies.findByCode("EUR").orElseGet(() -> new Currency("EUR")); // null rate
        currencies.saveAndFlush(eur);

        walletB = accounts.findByName("B").orElseGet(() -> accounts.saveAndFlush(
                new Account("B", new BigDecimal("1000.00"), brl, null))).getId();
        walletU = accounts.findByName("U").orElseGet(() -> accounts.saveAndFlush(
                new Account("U", new BigDecimal("0.00"), usd, null))).getId();
        walletE = accounts.findByName("E").orElseGet(() -> accounts.saveAndFlush(
                new Account("E", new BigDecimal("500.00"), eur, null))).getId();
        catId = categories.findByName("F").orElseGet(() -> categories.saveAndFlush(
                new Category("F", null))).getId();
    }

    @Test
    void endDateIsInclusive() throws Exception {
        Account b = accounts.findById(walletB).orElseThrow();
        transactions.saveAndFlush(new Transaction(new BigDecimal("100.00"), TransactionType.EXPENSE,
                LocalDate.now().plusDays(10), "BRL", null, "X", b, null,
                categories.findById(catId).orElseThrow(), null, true));

        mockMvc.perform(get("/api/forecast")
                        .param("startDate", LocalDate.now().plusDays(10).toString())
                        .param("endDate", LocalDate.now().plusDays(10).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(1))
                .andExpect(jsonPath("$.points[0].date").value(LocalDate.now().plusDays(10).toString()))
                .andExpect(jsonPath("$.points[0].totalBalance").value("1400")); // 900 BRL + 500 EUR 1:1 fallback
    }

    @Test
    void forecastIsIdempotentAndSideEffectFree() throws Exception {
        Account b = accounts.findById(walletB).orElseThrow();
        transactions.saveAndFlush(new Transaction(new BigDecimal("100.00"), TransactionType.EXPENSE,
                LocalDate.now(), "BRL", null, "X", b, null,
                categories.findById(catId).orElseThrow(), null, true));

        String first = mockMvc.perform(get("/api/forecast")
                        .param("startDate", LocalDate.now().toString())
                        .param("endDate", LocalDate.now().plusDays(30).toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String second = mockMvc.perform(get("/api/forecast")
                        .param("startDate", LocalDate.now().toString())
                        .param("endDate", LocalDate.now().plusDays(30).toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(first).isEqualTo(second); // repeated GETs identical
        // Nothing persisted: counts unchanged
        assertThat(transactions.count()).isEqualTo(1);
        assertThat(templates.count()).isZero();
    }

    @Test
    void forecastTodayMatchesRealConsolidatedBalance() throws Exception {
        // BRL 1000×1.00 + USD 0×5.20 = 1000; EUR 500 has NO rate → 1:1 fallback → +500 = 1500
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].totalBalance").value("1500"))
                .andExpect(jsonPath("$.warnings[?(@.currency == 'EUR')].code").value("MISSING_EXCHANGE_RATE"));
    }

    @Test
    void missingRateUsesOneToOneFallbackWithWarning() throws Exception {
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusDays(5).toString()))
                .andExpect(jsonPath("$.warnings[?(@.currency == 'EUR')].code").value("MISSING_EXCHANGE_RATE"))
                .andExpect(jsonPath("$.warnings.length()").value(1));
    }

    @Test
    void templateInstancesEnterProjectionOnOccurrenceDays() throws Exception {
        Account b = accounts.findById(walletB).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        // MONTHLY expense of 100 on the 15th, starting next month
        LocalDate start = today.plusMonths(1).withDayOfMonth(15);
        templates.saveAndFlush(new RecurringTemplate(new BigDecimal("100.00"), TransactionType.EXPENSE,
                start, null, RecurrenceInterval.MONTHLY, false, false,
                "BRL", "Rent", null, b, null, cat, null));

        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusMonths(2).withDayOfMonth(20).toString()))
                .andExpect(status().isOk())
                // Occurrence day: 1000 (initial) - 100 = 900
                .andExpect(jsonPath("$.points[?(@.date == '" + start + "')].totalBalance").value("1400"))
                // Day before the occurrence: still 1500 (1000 BRL + 500 EUR fallback)
                .andExpect(jsonPath("$.points[?(@.date == '" + start.minusDays(1) + "')].totalBalance").value("1500"));
    }

    @Test
    void sameCurrencyTransferIsNetZeroPerDay() throws Exception {
        Account b = accounts.findById(walletB).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        LocalDate day = today.plusDays(3);
        // Same-currency pair: B (BRL) -> B2 (BRL)
        Account b2 = accounts.findByName("B2").orElseGet(() -> accounts.saveAndFlush(
                new Account("B2", new BigDecimal("0.00"), currencies.findByCode("BRL").orElseThrow(), null)));
        templates.saveAndFlush(new RecurringTemplate(new BigDecimal("50.00"), TransactionType.TRANSFER,
                day, null, RecurrenceInterval.DAILY, false, false,
                "BRL", null, null, b, b2, cat, null));

        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", day.toString()))
                .andExpect(status().isOk())
                // Transfer day: totals unchanged (net zero) — BRL total = 1000 (B) + 0 (B2) + EUR fallback 500
                .andExpect(jsonPath("$.points[?(@.date == '" + day + "')].totalBalance").value("1500"));
    }

    @Test
    void confirmSimulationChangesOnlyTheDisplayedResult() throws Exception {
        Account b = accounts.findById(walletB).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        LocalDate day1 = today.plusDays(1);
        LocalDate day2 = today.plusDays(2);
        RecurringTemplate tpl = templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("60.00"), TransactionType.EXPENSE, day1, null,
                RecurrenceInterval.DAILY, false, false, "BRL", "Gym", null, b, null, cat, null));
        // day1 is SKIPPED (stays out of the projection); day2 is a normal pending instance
        skipped.saveAndFlush(new SkippedOccurrence(tpl, day1));

        String base = mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusDays(2).toString()))
                .andExpect(status().isOk())
                // day1 skipped (1500 = 1000 BRL + 500 EUR fallback), day2 included (1440)
                .andExpect(jsonPath("$.points[?(@.date == '" + day1 + "')].totalBalance").value("1500"))
                .andExpect(jsonPath("$.points[?(@.date == '" + day2 + "')].totalBalance").value("1440"))
                .andReturn().getResponse().getContentAsString();

        // simulate CONFIRM of the skipped day1 → it re-enters the projection (1440)
        String withConfirm = mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusDays(2).toString())
                        .param("simulateConfirm", tpl.getId() + ":" + day1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[?(@.date == '" + day1 + "')].totalBalance").value("1440"))
                .andReturn().getResponse().getContentAsString();

        // simulate SKIP of the normal day2 → it leaves the projection (1500)
        String withSkip = mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.plusDays(2).toString())
                        .param("simulateSkip", tpl.getId() + ":" + day2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[?(@.date == '" + day2 + "')].totalBalance").value("1500"))
                .andReturn().getResponse().getContentAsString();

        assertThat(withConfirm).isNotEqualTo(base); // simulation changes the displayed curve
        assertThat(withSkip).isNotEqualTo(base);
        // ...but nothing was persisted
        assertThat(transactions.count()).isZero();
        assertThat(templates.count()).isEqualTo(1);
    }

    @Test
    void sameDayConfirmedTransactionIsNotDoubleCounted() throws Exception {
        // Regression (adversarial review): a confirmed transaction dated TODAY is in the
        // balance cache; the forecast must NOT add it again as a day impact (KPI 02).
        Account b = accounts.findById(walletB).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        transactions.saveAndFlush(new Transaction(new BigDecimal("100.00"), TransactionType.EXPENSE,
                today, "BRL", null, "X", b, null, cat, null, true));
        balanceRecalculation.recalculate(b); // like a real create: cache = 900

        // Real consolidated balance at today: 900 BRL + 0 USD + 500 EUR (1:1 fallback) = 1400
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].totalBalance").value("1400"));

        mockMvc.perform(get("/api/internal/kpi02-audit").param("date", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.differencePercent").value("0")); // < 2% (exactly 0)
    }

    @Test
    void confirmedOccurrenceIsNotDoubleCountedInProjection() throws Exception {
        // Regression (adversarial review): after the startup catch-up confirms today's
        // occurrence, the forecast must show the transaction ONCE — not also the
        // in-memory instance on the same date (ADR-011 de-dup).
        Account b = accounts.findById(walletB).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        RecurringTemplate tpl = templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("60.00"), TransactionType.EXPENSE, today, null,
                RecurrenceInterval.DAILY, true, false, "BRL", "Gym", null, b, null, cat, null));
        // Simulate the startup catch-up: materialize today's occurrence as a confirmed tx
        transactions.saveAndFlush(new Transaction(new BigDecimal("60.00"), TransactionType.EXPENSE,
                today, "BRL", "Gym", null, b, null, cat, null, true));
        // mark it as generated by the template (ADR-011)
        Transaction tx = transactions.findAll().get(0);
        tx.setTemplate(tpl);
        transactions.saveAndFlush(tx);
        balanceRecalculation.recalculate(b); // cache = 940

        // 1000 - 60 = 940 BRL + 500 EUR fallback = 1440 (tx counted once)
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", today.toString())
                        .param("endDate", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points[0].totalBalance").value("1440"));
    }

    @Test
    void invalidDateRangeReturns400() throws Exception {
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", "2025-06-01")
                        .param("endDate", "2025-01-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
    }

    @Test
    void kpi02AuditReportsZeroDifferenceOnToday() throws Exception {
        mockMvc.perform(get("/api/internal/kpi02-audit").param("date", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.differencePercent").value("0"))
                .andExpect(jsonPath("$.forecastTotal").value("1500"))
                .andExpect(jsonPath("$.realTotal").value("1500"));
    }
}
