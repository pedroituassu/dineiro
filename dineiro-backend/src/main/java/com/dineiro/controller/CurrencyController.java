package com.dineiro.controller;

import com.dineiro.dto.CurrencyRateRequest;
import com.dineiro.dto.CurrencyResponse;
import com.dineiro.service.CurrencyService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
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
    public List<CurrencyResponse> list() {
        return currencyService.list();
    }

    @PutMapping("/{code}")
    public CurrencyResponse setRate(@PathVariable String code,
                                    @Valid @RequestBody CurrencyRateRequest request) {
        return currencyService.setRate(code.trim().toUpperCase(Locale.ROOT),
                request.exchangeRateToBase());
    }
}
