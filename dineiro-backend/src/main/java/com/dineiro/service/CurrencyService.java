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
 * Currency catalog (S2 — Domain 4.4, ADR-002): the exchange rate belongs to
 * the CURRENCY, relative to the current base currency; a currency is created
 * implicitly on first use with a null rate (rule 5).
 */
@Service
public class CurrencyService {

    private final CurrencyRepository currencyRepository;

    public CurrencyService(CurrencyRepository currencyRepository) {
        this.currencyRepository = currencyRepository;
    }

    @Transactional(readOnly = true)
    public List<CurrencyResponse> list() {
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
        Currency currency = currencyRepository.findByCode(code)
                .orElseGet(() -> currencyRepository.save(new Currency(code))); // rule 5
        currency.setExchangeRateToBase(rate);
        currencyRepository.save(currency);
        return new CurrencyResponse(currency.getCode(), currency.getExchangeRateToBase(),
                currency.getUpdatedAt());
    }
}
