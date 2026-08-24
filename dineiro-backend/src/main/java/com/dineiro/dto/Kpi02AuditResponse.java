package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Internal KPI 02 audit (S5 — §7 KPI 02, NOT part of the public §6 API):
 * daily percentage difference between the forecast total and the real
 * consolidated balance at a date. Error margin target < 2%.
 */
public record Kpi02AuditResponse(
        LocalDate date,
        String baseCurrency,
        BigDecimal forecastTotal,
        BigDecimal realTotal,
        BigDecimal differencePercent) {
}
