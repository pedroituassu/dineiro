package com.dineiro.service;

import com.dineiro.dto.CurrencyResponse;
import com.dineiro.entity.Currency;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.CurrencyRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Currency catalog (S2 — Domain 4.4, ADR-002, ADR-015): the exchange rate belongs
 * to the CURRENCY, relative to the current base currency; a currency is created
 * implicitly on first use with a null rate (rule 5).
 *
 * <p>ADR-015: the base currency's rate is ALWAYS 1 — defined automatically, never
 * null (the row is created implicitly on first access); setting a rate for the
 * base is refused ({@code BASE_RATE_FIXED}); non-base rates are deletable via
 * {@link #deleteRate(String)} and the base rate is never deletable.</p>
 */
@Service
public class CurrencyService {

    private final CurrencyRepository currencyRepository;
    private final SettingsService settingsService;

    public CurrencyService(CurrencyRepository currencyRepository,
                           SettingsService settingsService) {
        this.currencyRepository = currencyRepository;
        this.settingsService = settingsService;
    }

    /**
     * ADR-015: the base currency always appears with rate 1 (auto-created/defined).
     * NOT read-only: the ensure may persist the base row.
     */
    @Transactional
    public List<CurrencyResponse> list() {
        ensureBaseCurrencyRate();
        return currencyRepository.findAll().stream()
                .sorted(Comparator.comparing(Currency::getCode))
                .map(c -> new CurrencyResponse(c.getCode(), c.getExchangeRateToBase(), c.getUpdatedAt()))
                .toList();
    }

    @Transactional
    public CurrencyResponse setRate(String code, BigDecimal rate) {
        if (rate == null || rate.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EXCHANGE_RATE",
                    "Exchange rate must be a positive decimal.", "exchangeRateToBase");
        }
        if (isBaseCurrency(code)) {
            // ADR-015: the base currency's rate is always 1 — never set manually.
            throw new ApiException(HttpStatus.BAD_REQUEST, "BASE_RATE_FIXED",
                    "The base currency rate is always 1.", "exchangeRateToBase");
        }
        Currency currency = currencyRepository.findByCode(code)
                .orElseGet(() -> currencyRepository.save(new Currency(code))); // rule 5
        currency.setExchangeRateToBase(rate);
        currencyRepository.save(currency);
        return new CurrencyResponse(currency.getCode(), currency.getExchangeRateToBase(),
                currency.getUpdatedAt());
    }

    /**
     * ADR-015: delete a non-base currency's rate (back to null → yellow alert +
     * transfer refusal return). The base currency's rate is never deletable.
     */
    @Transactional
    public void deleteRate(String code) {
        if (isBaseCurrency(code)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BASE_RATE_FIXED",
                    "The base currency rate is always 1 and cannot be deleted.", "exchangeRateToBase");
        }
        Currency currency = currencyRepository.findByCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CURRENCY_NOT_FOUND",
                        "Currency not found."));
        currency.setExchangeRateToBase(null);
        currencyRepository.save(currency);
    }

    private boolean isBaseCurrency(String code) {
        return settingsService.currentBaseCurrency().equals(code.trim().toUpperCase(java.util.Locale.ROOT));
    }

    /** ADR-015: the current base currency's row exists with rate exactly 1. */
    private void ensureBaseCurrencyRate() {
        String baseCode = settingsService.currentBaseCurrency();
        Currency base = currencyRepository.findByCode(baseCode)
                .orElseGet(() -> currencyRepository.save(new Currency(baseCode)));
        if (base.getExchangeRateToBase() == null
                || base.getExchangeRateToBase().compareTo(BigDecimal.ONE) != 0) {
            base.setExchangeRateToBase(BigDecimal.ONE);
            currencyRepository.save(base);
        }
    }
}
