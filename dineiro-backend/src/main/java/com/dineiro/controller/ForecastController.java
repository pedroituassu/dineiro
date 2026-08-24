package com.dineiro.controller;

import com.dineiro.dto.ForecastResponse;
import com.dineiro.dto.Kpi02AuditResponse;
import com.dineiro.service.ForecastService;
import com.dineiro.service.ForecastService.OccurrenceKey;
import com.dineiro.service.ForecastService.SimulationAction;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Forecast (S5 — FR07; endpoint 21 per §6): idempotent, side-effect-free,
 * never persists. Optional additive simulation params ({@code simulateConfirm}/
 * {@code simulateSkip} = {@code <templateId>:<yyyy-MM-dd>}, repeatable) change
 * only the displayed result (Domain 4.5 invariant 5; used by the FR07
 * confirm/skip simulation).
 */
@RestController
@RequestMapping("/api")
public class ForecastController {

    private final ForecastService forecastService;

    public ForecastController(ForecastService forecastService) {
        this.forecastService = forecastService;
    }

    @GetMapping("/forecast")
    @Operation(summary = "Forecast: day-by-day total balance over the INCLUSIVE [startDate, endDate] window")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Forecast (idempotent, never persists)"),
            @ApiResponse(responseCode = "400", description = "Invalid date range")
    })
    public ForecastResponse forecast(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(name = "simulateConfirm", required = false) List<String> simulateConfirm,
            @RequestParam(name = "simulateSkip", required = false) List<String> simulateSkip) {
        LocalDate start = startDate != null ? startDate : LocalDate.now();
        LocalDate end = endDate != null ? endDate : start.plusDays(365);
        return forecastService.forecast(start, end,
                parseSimulations(simulateConfirm, simulateSkip));
    }

    /** Internal KPI 02 audit — NOT part of the public §6 API (§7 validation method). */
    @GetMapping("/internal/kpi02-audit")
    @Operation(summary = "Internal KPI 02 audit (not part of the public contract)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Daily percentage difference"))
    public Kpi02AuditResponse kpi02Audit(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return forecastService.kpi02Audit(date != null ? date : LocalDate.now());
    }

    private Map<OccurrenceKey, SimulationAction> parseSimulations(List<String> confirms,
                                                                  List<String> skips) {
        Map<OccurrenceKey, SimulationAction> simulations = new HashMap<>();
        if (confirms != null) {
            for (String entry : confirms) {
                String[] parts = entry.split(":");
                simulations.put(new OccurrenceKey(UUID.fromString(parts[0].trim()),
                        LocalDate.parse(parts[1].trim())), SimulationAction.CONFIRM);
            }
        }
        if (skips != null) {
            for (String entry : skips) {
                String[] parts = entry.split(":");
                simulations.put(new OccurrenceKey(UUID.fromString(parts[0].trim()),
                        LocalDate.parse(parts[1].trim())), SimulationAction.SKIP);
            }
        }
        return simulations;
    }
}
