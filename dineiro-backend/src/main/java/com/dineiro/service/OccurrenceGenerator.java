package com.dineiro.service;

import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.RecurrenceInterval;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Deterministic occurrence generation (S5 — Domain 4.6, ADR-004).
 *
 * <p>Rules implemented:</p>
 * <ul>
 *   <li>Occurrences advance from {@code start_date} by the interval
 *       (DAILY/WEEKLY/MONTHLY/YEARLY).</li>
 *   <li>{@code end_date} is EXCLUSIVE: occurrences on/after it are not generated
 *       (rule 3).</li>
 *   <li>MONTHLY/YEARLY clamping: 01/31 → 02/28|02/29; 02/29 → 02/28 in non-leap
 *       years; day 30/31 clamps to the target month's last day; never advances
 *       to the next month.</li>
 *   <li>{@code lastDayOfMonth} (MONTHLY): every occurrence falls on the last day
 *       of its month, regardless of the start day (rule 4).</li>
 *   <li>DAILY/WEEKLY: no clamping (WEEKLY keeps the start weekday).</li>
 * </ul>
 * Pure {@code LocalDate} arithmetic — deterministic, timezone/locale-independent.
 */
@Component
public class OccurrenceGenerator {

    public List<LocalDate> occurrences(RecurringTemplate template, LocalDate from, LocalDate toInclusive) {
        LocalDate stop = toInclusive;
        if (template.getEndDate() != null) {
            LocalDate exclusiveEnd = template.getEndDate().minusDays(1); // rule 3: before end_date
            if (exclusiveEnd.isBefore(stop)) {
                stop = exclusiveEnd;
            }
        }
        Integer count = template.getOccurrenceCount();
        LocalDate start;
        if (count != null) {
            // Quantity-first duration (ADR-013/FR05.4): the count limits the GLOBAL
            // sequence from start_date, so generation begins at start_date and stops
            // once `count` occurrences exist; the window filter below then drops the
            // ones before `from`. Bounded by the count itself, so it stays cheap.
            start = template.getStartDate();
        } else {
            start = template.getStartDate().isAfter(from) ? template.getStartDate() : from;
        }
        if (start.isAfter(stop)) {
            return List.of();
        }

        List<LocalDate> result = new ArrayList<>();
        switch (template.getInterval()) {
            case DAILY -> {
                for (LocalDate d = start; !d.isAfter(stop); d = d.plusDays(1)) {
                    result.add(d);
                    if (count != null && result.size() >= count) {
                        break;
                    }
                }
            }
            case WEEKLY -> {
                for (LocalDate d = start; !d.isAfter(stop); d = d.plusWeeks(1)) {
                    result.add(d);
                    if (count != null && result.size() >= count) {
                        break;
                    }
                }
            }
            case MONTHLY -> monthly(template, start, stop, result, count);
            case YEARLY -> yearly(template, start, stop, result, count);
        }
        if (count != null) {
            result.removeIf(d -> d.isBefore(from));
        }
        return result;
    }

    private void monthly(RecurringTemplate template, LocalDate start, LocalDate stop, List<LocalDate> result,
                         Integer count) {
        YearMonth first = YearMonth.from(start);
        YearMonth last = YearMonth.from(stop);
        if (template.isLastDayOfMonth()) {
            for (YearMonth ym = first; !ym.isAfter(last); ym = ym.plusMonths(1)) {
                LocalDate occurrence = ym.atEndOfMonth();
                if (!occurrence.isBefore(start) && !occurrence.isAfter(stop)) {
                    result.add(occurrence);
                    if (count != null && result.size() >= count) {
                        return;
                    }
                }
            }
            return;
        }
        int day = start.getDayOfMonth();
        for (YearMonth ym = first; !ym.isAfter(last); ym = ym.plusMonths(1)) {
            int clamped = Math.min(day, ym.lengthOfMonth()); // 31 -> last day; 30 -> 28/29/30
            LocalDate occurrence = ym.atDay(clamped);
            if (!occurrence.isBefore(start) && !occurrence.isAfter(stop)) {
                result.add(occurrence);
                if (count != null && result.size() >= count) {
                    return;
                }
            }
        }
    }

    private void yearly(RecurringTemplate template, LocalDate start, LocalDate stop, List<LocalDate> result,
                        Integer count) {
        int month = start.getMonthValue();
        int day = start.getDayOfMonth();
        for (int year = start.getYear(); year <= stop.getYear(); year++) {
            YearMonth ym = YearMonth.of(year, month);
            int clamped = Math.min(day, ym.lengthOfMonth()); // 02/29 -> 02/28 in non-leap years
            LocalDate occurrence = ym.atDay(clamped);
            if (!occurrence.isBefore(start) && !occurrence.isAfter(stop)) {
                result.add(occurrence);
                if (count != null && result.size() >= count) {
                    return;
                }
            }
        }
    }
}
