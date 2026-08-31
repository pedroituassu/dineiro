package com.dineiro.controller;

import com.dineiro.dto.CurrencyRateRequest;
import com.dineiro.dto.CurrencyResponse;
import com.dineiro.service.CurrencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Currencies (S2 — Domain 4.4; endpoints 22–23 per §6).
 */
@RestController
@RequestMapping("/api/currencies")
public class CurrencyController {

    private final CurrencyService currencyService;

    public CurrencyController(CurrencyService currencyService) {
        this.currencyService = currencyService;
    }

    @GetMapping
    @Operation(summary = "List currencies")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Currencies"))
    public List<CurrencyResponse> list() {
        return currencyService.list();
    }

    @PutMapping("/{code}")
    @Operation(summary = "Set a currency's exchange rate to base (implicitly created on first use; refused for the base currency — rate always 1, ADR-015)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Rate updated"),
            @ApiResponse(responseCode = "400", description = "Invalid rate, or BASE_RATE_FIXED for the base currency"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public CurrencyResponse setRate(@PathVariable String code,
                                    @Valid @RequestBody CurrencyRateRequest request) {
        return currencyService.setRate(code.trim().toUpperCase(Locale.ROOT),
                request.exchangeRateToBase());
    }

    @DeleteMapping("/{code}/rate")
    @Operation(summary = "Delete a non-base currency's exchange rate (back to null; the base rate is never deletable, ADR-015)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Rate deleted"),
            @ApiResponse(responseCode = "400", description = "BASE_RATE_FIXED for the base currency"),
            @ApiResponse(responseCode = "404", description = "Currency not found")
    })
    public ResponseEntity<Void> deleteRate(@PathVariable String code) {
        currencyService.deleteRate(code.trim().toUpperCase(Locale.ROOT));
        return ResponseEntity.noContent().build();
    }
}
