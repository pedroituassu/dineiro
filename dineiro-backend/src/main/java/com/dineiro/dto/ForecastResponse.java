package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Forecast response (S5 — FR07, Domain 4.5, §6 example; ADR-014): the day-by-day
 * total balance in the base currency over the INCLUSIVE [startDate, endDate]
 * window, plus one per-account series (colored with {@code ACCOUNT.color}) and
 * warnings for currencies without a defined rate (1:1 fallback applied).
 * {@code points[].totalBalance} is kept for backward compatibility (combined
 * line); {@code series} aligns to the same dates. Reading the forecast is
 * idempotent and side-effect-free.
 */
public record ForecastResponse(
        String baseCurrency,
        LocalDate startDate,
        LocalDate endDate,
        List<ForecastPoint> points,
        List<AccountSeries> series,
        List<ForecastWarning> warnings) {

    public record ForecastPoint(LocalDate date, BigDecimal totalBalance) {
    }

    /** One line per active account — balance(account, d) per day (ADR-014). */
    public record AccountSeries(UUID accountId, String name, String color, String currency,
                                List<AccountSeriesPoint> points) {
    }

    public record AccountSeriesPoint(LocalDate date, BigDecimal balance) {
    }

    public record ForecastWarning(String code, String currency) {
    }
}
