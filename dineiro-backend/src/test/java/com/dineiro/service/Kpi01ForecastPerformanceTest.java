package com.dineiro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dineiro.dto.ForecastResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * KPI 01 HARD GATE (S5 — NFR03, §7): the forecast for 5 years (1,825 days)
 * with 300 recurring templates must compute in < 300 ms.
 * A warm-up call precedes the measured one so JIT state is representative.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s5-kpi01-test.db?foreign_keys=on")
@ActiveProfiles("local")
class Kpi01ForecastPerformanceTest {

    @Autowired
    private ForecastService forecastService;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private RecurringTemplateRepository templates;

    private LocalDate start;
    private LocalDate end;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        List<Account> walletAccounts = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            int index = i; // effectively final for the lambda
            walletAccounts.add(accounts.findByName("W" + index).orElseGet(() -> accounts.saveAndFlush(
                    new Account("W" + index, new BigDecimal("1000.00"), brl, null))));
        }
        Category cat = categories.findByName("Perf").orElseGet(() -> categories.saveAndFlush(
                new Category("Perf", null)));

        // 300 recurring templates (mixed intervals; mostly DAILY/WEEKLY/MONTHLY)
        if (templates.count() == 0) {
            RecurrenceInterval[] intervals = {RecurrenceInterval.DAILY, RecurrenceInterval.WEEKLY,
                    RecurrenceInterval.MONTHLY, RecurrenceInterval.MONTHLY, RecurrenceInterval.YEARLY};
            for (int i = 0; i < 300; i++) {
                Account source = walletAccounts.get(i % walletAccounts.size());
                templates.saveAndFlush(new RecurringTemplate(
                        new BigDecimal("10.00"), TransactionType.EXPENSE,
                        LocalDate.now().minusDays(1), null,
                        intervals[i % intervals.length], false, false,
                        "BRL", "Perf " + i, null, source, null, cat, null));
            }
        }
        start = LocalDate.now();
        end = start.plusDays(1824); // 1,825 days inclusive
    }

    @Test
    void forecast1825DaysWith300TemplatesUnder300ms() {
        // Warm-up (representative JIT state)
        forecastService.forecast(start, start.plusDays(30), Map.of());

        long t0 = System.nanoTime();
        ForecastResponse response = forecastService.forecast(start, end, Map.of());
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

        assertThat(response.points()).hasSize(1825); // inclusive end date
        System.out.println("KPI 01 elapsed: " + elapsedMs + " ms (1,825 days × 300 templates, target < 300 ms)");
        assertThat(elapsedMs)
                .as("KPI 01: 1,825 days × 300 templates must compute in < 300 ms (was %d ms)", elapsedMs)
                .isLessThan(300);
    }
}
