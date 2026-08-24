package com.dineiro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.TransactionType;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * S5 DoD — Domain 4.6 calendar rules: clamping (01/31→02/28, 02/29→02/28,
 * 30/31 rules), lastDayOfMonth, EXCLUSIVE end_date, determinism, no clamping
 * for DAILY/WEEKLY.
 */
class OccurrenceCalendarTest {

    private final OccurrenceGenerator generator = new OccurrenceGenerator();

    private RecurringTemplate template(LocalDate start, LocalDate end, RecurrenceInterval interval,
                                       boolean lastDayOfMonth) {
        return new RecurringTemplate(new java.math.BigDecimal("10.00"), TransactionType.EXPENSE,
                start, end, interval, false, lastDayOfMonth, "BRL", null, null,
                null, null, null, null);
    }

    @Test
    void monthlyStartOn31ClampsToShorterMonths() {
        // 2025-01-31 → Feb (non-leap 2025): 02/28, never 03/01
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2025, 1, 31), null, RecurrenceInterval.MONTHLY, false),
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 3, 31));
        assertThat(dates).containsExactly(
                LocalDate.of(2025, 1, 31),
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2025, 3, 31));
    }

    @Test
    void monthlyStartOn29FebClampsInNonLeapYears() {
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2024, 2, 29), null, RecurrenceInterval.MONTHLY, false),
                LocalDate.of(2024, 2, 1), LocalDate.of(2025, 3, 31));
        assertThat(dates).containsExactly(
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2024, 3, 29),
                LocalDate.of(2024, 4, 29),
                LocalDate.of(2024, 5, 29),
                LocalDate.of(2024, 6, 29),
                LocalDate.of(2024, 7, 29),
                LocalDate.of(2024, 8, 29),
                LocalDate.of(2024, 9, 29),
                LocalDate.of(2024, 10, 29),
                LocalDate.of(2024, 11, 29),
                LocalDate.of(2024, 12, 29),
                LocalDate.of(2025, 1, 29),
                LocalDate.of(2025, 2, 28), // 02/29 → 02/28 in 2025
                LocalDate.of(2025, 3, 29));
    }

    @Test
    void monthlyStartOn30Keeps30ElseLastDay() {
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2025, 4, 30), null, RecurrenceInterval.MONTHLY, false),
                LocalDate.of(2025, 4, 1), LocalDate.of(2025, 6, 30));
        assertThat(dates).containsExactly(
                LocalDate.of(2025, 4, 30),
                LocalDate.of(2025, 5, 30), // May has 31 days → 30 kept
                LocalDate.of(2025, 6, 30));
    }

    @Test
    void lastDayOfMonthModeAlwaysFallsOnLastDay() {
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2025, 1, 15), null, RecurrenceInterval.MONTHLY, true),
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 4, 30));
        assertThat(dates).containsExactly(
                LocalDate.of(2025, 1, 31),
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2025, 3, 31),
                LocalDate.of(2025, 4, 30));
    }

    @Test
    void endDateIsExclusive() {
        // end 2025-03-10: occurrences must be BEFORE it → 03/15 excluded
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 3, 10),
                        RecurrenceInterval.MONTHLY, false),
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 6, 30));
        assertThat(dates).containsExactly(
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 2, 15));
    }

    @Test
    void dailyAndWeeklyHaveNoClamping() {
        List<LocalDate> daily = generator.occurrences(
                template(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 2, 3),
                        RecurrenceInterval.DAILY, false),
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 3, 1));
        assertThat(daily).containsExactly(
                LocalDate.of(2025, 1, 31),
                LocalDate.of(2025, 2, 1),
                LocalDate.of(2025, 2, 2));

        List<LocalDate> weekly = generator.occurrences(
                template(LocalDate.of(2025, 1, 30), null, RecurrenceInterval.WEEKLY, false),
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 15));
        // same weekday as start (Thursday): 01/30, 02/06, 02/13
        assertThat(weekly).containsExactly(
                LocalDate.of(2025, 1, 30),
                LocalDate.of(2025, 2, 6),
                LocalDate.of(2025, 2, 13));
    }

    @Test
    void yearlyClampsFeb29ToFeb28() {
        List<LocalDate> dates = generator.occurrences(
                template(LocalDate.of(2024, 2, 29), null, RecurrenceInterval.YEARLY, false),
                LocalDate.of(2024, 1, 1), LocalDate.of(2026, 12, 31));
        assertThat(dates).containsExactly(
                LocalDate.of(2024, 2, 29), // leap
                LocalDate.of(2025, 2, 28), // non-leap → clamp, never 03/01
                LocalDate.of(2026, 2, 28));
    }

    @Test
    void generationIsDeterministic() {
        RecurringTemplate template = template(LocalDate.of(2025, 1, 31),
                LocalDate.of(2026, 12, 31), RecurrenceInterval.MONTHLY, false);
        List<LocalDate> first = generator.occurrences(template, LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31));
        List<LocalDate> second = generator.occurrences(template, LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31));
        assertThat(first).isEqualTo(second); // two executions → identical dates (Domain 4.6 determinism)
        assertThat(first).hasSize(12);
    }
}
