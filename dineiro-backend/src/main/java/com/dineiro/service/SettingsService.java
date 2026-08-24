package com.dineiro.service;

import com.dineiro.dto.SettingsResponse;
import com.dineiro.entity.AppSettings;
import com.dineiro.entity.Currency;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AppSettingsRepository;
import com.dineiro.repository.CurrencyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * APP_SETTINGS singleton + base currency switching (S2 — Domain 4.4, ADR-002).
 *
 * <p>Rules implemented:</p>
 * <ol>
 *   <li>The base currency is a persistent domain configuration (single row).</li>
 *   <li>Switching base B → B' requires rate(B') defined, else 400 with the
 *       spec message; all rates are recalculated {@code new_rate(m) = rate(m) ÷ rate(B')},
 *       in particular {@code new_rate(B') = 1}.</li>
 *   <li>Persisted values are always relative to the CURRENT base currency.</li>
 * </ol>
 */
@Service
public class SettingsService {

    /** Default base currency on first run (spec uses BRL throughout its examples). */
    public static final String DEFAULT_BASE_CURRENCY = "BRL";

    private static final int RATE_SCALE = 10;

    private final AppSettingsRepository settingsRepository;
    private final CurrencyRepository currencyRepository;

    public SettingsService(AppSettingsRepository settingsRepository,
                           CurrencyRepository currencyRepository) {
        this.settingsRepository = settingsRepository;
        this.currencyRepository = currencyRepository;
    }

    @Transactional(readOnly = true)
    public SettingsResponse get() {
        return toResponse(requireSingleton());
    }

    /** Current base currency (used by the forecast engine — Domain 4.5 consolidation). */
    @Transactional(readOnly = true)
    public String currentBaseCurrency() {
        return requireSingleton().getBaseCurrency();
    }

    @Transactional
    public SettingsResponse setBaseCurrency(String newBase) {
        AppSettings settings = requireSingleton();
        if (settings.getBaseCurrency().equals(newBase)) {
            return toResponse(settings);
        }
        Currency target = currencyRepository.findByCode(newBase)
                .orElseGet(() -> currencyRepository.save(new Currency(newBase)));
        if (target.getExchangeRateToBase() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BASE_CURRENCY_RATE_NOT_DEFINED",
                    "Define the rate of currency " + newBase + " before making it the base currency.",
                    "baseCurrency");
        }
        BigDecimal divisor = target.getExchangeRateToBase();
        for (Currency currency : currencyRepository.findAll()) {
            if (currency.getExchangeRateToBase() != null) {
                // new_rate(m) = rate(m) ÷ rate(B') (Domain 4.4 rule 2)
                currency.setExchangeRateToBase(
                        currency.getExchangeRateToBase().divide(divisor, RATE_SCALE, RoundingMode.HALF_UP)
                                .stripTrailingZeros());
            }
        }
        settings.setBaseCurrency(newBase);
        settingsRepository.save(settings);
        return toResponse(settings);
    }

    /** Exactly one APP_SETTINGS row (singleton) — created with the default base on first access. */
    private AppSettings requireSingleton() {
        List<AppSettings> all = settingsRepository.findAll();
        if (all.isEmpty()) {
            return settingsRepository.save(new AppSettings(DEFAULT_BASE_CURRENCY));
        }
        return all.get(0);
    }

    private SettingsResponse toResponse(AppSettings settings) {
        return new SettingsResponse(settings.getBaseCurrency(), settings.getUpdatedAt());
    }
}
