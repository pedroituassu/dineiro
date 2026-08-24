package com.dineiro.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Forecast response (S5 — FR07, Domain 4.5, §6 example): the day-by-day total
 * balance in the base currency over the INCLUSIVE [startDate, endDate] window,
 * plus warnings for currencies without a defined rate (1:1 fallback applied).
 * Reading the forecast is idempotent and side-effect-free.
 */
public record ForecastResponse(
        String baseCurrency,
        LocalDate startDate,
        LocalDate endDate,
        List<ForecastPoint> points,
        List<ForecastWarning> warnings) {

    public record ForecastPoint(LocalDate date, java.math.BigDecimal totalBalance) {
    }

    public record ForecastWarning(String code, String currency) {
    }
}
