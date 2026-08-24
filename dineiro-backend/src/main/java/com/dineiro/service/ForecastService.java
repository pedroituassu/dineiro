package com.dineiro.service;

import com.dineiro.dto.ForecastResponse;
import com.dineiro.dto.ForecastResponse.ForecastPoint;
import com.dineiro.dto.ForecastResponse.ForecastWarning;
import com.dineiro.dto.Kpi02AuditResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Forecast engine (S5 — Domain 4.5, FR07; KPI 01, KPI 02; ADR-004/005).
 *
 * <p>Deterministic day-by-day recursion over the INCLUSIVE [startDate, endDate]
 * window: {@code balance(account, d) = balance(account, d−1) + day_impact(account, d)},
 * starting from the persisted balance cache (Domain 4.2/4.3). Day impacts come
 * from (a) confirmed one-off transactions with {@code date = d} and (b) IN-MEMORY
 * instances of recurring templates whose occurrence date is {@code d}
 * (respecting start/end/interval; skipped occurrences and simulated skips are
 * excluded; simulated confirms are included). Consolidation multiplies each
 * account balance by its currency's rate; a missing rate triggers the
 * {@code MISSING_EXCHANGE_RATE} warning and a 1:1 fallback for that currency.
 *
 * <p><b>Idempotent and side-effect-free:</b> nothing is ever persisted — repeated
 * GETs with the same data produce identical results. Inactive accounts are out of
 * the forecast (Domain 4.9.2).</p>
 *
 * <p>Efficiency (KPI 01): all data is loaded with a handful of queries and bucketed
 * in memory; the per-day loop is pure arithmetic.</p>
 */
@Service
public class ForecastService {

    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int DIVISION_SCALE = 10;

    /** Simulation action for one template occurrence (confirm/skip), display-only. */
    public enum SimulationAction { CONFIRM, SKIP }

    private final AccountRepository accountRepository;
    private final CurrencyRepository currencyRepository;
    private final TransactionRepository transactionRepository;
    private final RecurringTemplateRepository templateRepository;
    private final SkippedOccurrenceRepository skippedOccurrenceRepository;
    private final OccurrenceGenerator occurrenceGenerator;
    private final SettingsService settingsService;

    public ForecastService(AccountRepository accountRepository,
                           CurrencyRepository currencyRepository,
                           TransactionRepository transactionRepository,
                           RecurringTemplateRepository templateRepository,
                           SkippedOccurrenceRepository skippedOccurrenceRepository,
                           OccurrenceGenerator occurrenceGenerator,
                           SettingsService settingsService) {
        this.accountRepository = accountRepository;
        this.currencyRepository = currencyRepository;
        this.transactionRepository = transactionRepository;
        this.templateRepository = templateRepository;
        this.skippedOccurrenceRepository = skippedOccurrenceRepository;
        this.occurrenceGenerator = occurrenceGenerator;
        this.settingsService = settingsService;
    }

    @Transactional(readOnly = true)
    public ForecastResponse forecast(LocalDate startDate, LocalDate endDate,
                                     Map<OccurrenceKey, SimulationAction> simulations) {
        if (startDate.isAfter(endDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE",
                    "startDate must not be after endDate.", "startDate");
        }
        String baseCurrency = settingsService.currentBaseCurrency();

        // Domain 4.9.2: inactive accounts stay out of the forecast
        List<Account> accounts = accountRepository.findAll().stream()
                .filter(Account::isActive)
                .toList();

        Map<String, BigDecimal> rateByCode = new HashMap<>();
        Set<String> missingRateCurrencies = new LinkedHashSet<>();
        for (Currency currency : currencyRepository.findAll()) {
            // Only defined rates enter the map; missing ones are tracked separately so
            // getOrDefault always yields the 1:1 fallback (never a null multiplicand).
            if (currency.getExchangeRateToBase() != null) {
                rateByCode.put(currency.getCode(), currency.getExchangeRateToBase());
            } else {
                missingRateCurrencies.add(currency.getCode());
            }
        }

        LocalDate today = LocalDate.now();
        Map<LocalDate, Map<UUID, BigDecimal>> dayImpacts = new HashMap<>();

        // (a) confirmed one-off transactions dated AFTER today only: the balance cache
        // (initial balance below) already includes every confirmed transaction with
        // date <= today (Domain 4.2/4.3), so including them as day impacts would
        // DOUBLE-COUNT them and break KPI 02 (<2% accuracy at d=today).
        LocalDate impactFrom = startDate.isAfter(today) ? startDate : today.plusDays(1);
        for (Transaction tx : transactionRepository.findConfirmedBetween(impactFrom, endDate)) {
            addTransactionImpacts(dayImpacts, tx.getDate(), tx);
        }

        // Initial adjustment: confirmed future transactions dated before startDate
        // enter the projection before the window (Domain 4.5) — only when start > today.
        Map<UUID, BigDecimal> initialAdjustment = new HashMap<>();
        if (startDate.isAfter(today)) {
            for (Transaction tx : transactionRepository.findConfirmedBetween(
                    today.plusDays(1), startDate.minusDays(1))) {
                accumulateImpacts(initialAdjustment, tx);
            }
        }

        // (b) in-memory recurring instances
        Set<OccurrenceKey> skippedKeys = new LinkedHashSet<>();
        for (SkippedOccurrence skipped : skippedOccurrenceRepository.findAll()) {
            skippedKeys.add(new OccurrenceKey(skipped.getTemplate().getId(), skipped.getOccurrenceDate()));
        }
        // Occurrences already materialized as confirmed transactions (ADR-011) must NOT
        // appear twice: the confirmed transaction is a day impact (date > today) or is
        // already inside the cache (date <= today).
        Set<OccurrenceKey> confirmedGeneratedKeys = new LinkedHashSet<>();
        for (Object[] pair : transactionRepository.findConfirmedGeneratedPairs()) {
            confirmedGeneratedKeys.add(new OccurrenceKey((UUID) pair[0], (LocalDate) pair[1]));
        }
        for (RecurringTemplate template : templateRepository.findAll()) {
            for (LocalDate occurrence : occurrenceGenerator.occurrences(template, startDate, endDate)) {
                OccurrenceKey key = new OccurrenceKey(template.getId(), occurrence);
                SimulationAction simulation = simulations.get(key);
                if (simulation == SimulationAction.SKIP) {
                    continue; // display-only skip
                }
                if (confirmedGeneratedKeys.contains(key) && simulation != SimulationAction.CONFIRM) {
                    continue; // already a real confirmed transaction — shown once via the tx
                }
                if (skippedKeys.contains(key) && simulation != SimulationAction.CONFIRM) {
                    continue; // skipped occurrences stay out unless simulated as confirmed
                }
                addTemplateImpacts(dayImpacts, occurrence, template, rateByCode, missingRateCurrencies);
            }
        }

        // Day-by-day recursion + consolidation
        Map<UUID, BigDecimal> balances = new HashMap<>();
        for (Account account : accounts) {
            balances.put(account.getId(),
                    account.getBalance().add(initialAdjustment.getOrDefault(account.getId(), ZERO)));
        }
        List<ForecastPoint> points = new ArrayList<>((int) (endDate.toEpochDay() - startDate.toEpochDay() + 1));
        for (LocalDate day = startDate; !day.isAfter(endDate); day = day.plusDays(1)) {
            Map<UUID, BigDecimal> impacts = dayImpacts.get(day);
            if (impacts != null) {
                impacts.forEach((accountId, impact) -> balances.merge(accountId, impact, BigDecimal::add));
            }
            BigDecimal total = ZERO;
            for (Account account : accounts) {
                BigDecimal rate = rateByCode.getOrDefault(account.getCurrency().getCode(), ONE); // 1:1 fallback
                total = total.add(balances.get(account.getId()).multiply(rate));
            }
            points.add(new ForecastPoint(day, total.stripTrailingZeros()));
        }

        List<ForecastWarning> warnings = missingRateCurrencies.stream()
                .filter(code -> accounts.stream()
                        .anyMatch(a -> a.getCurrency().getCode().equals(code)))
                .map(code -> new ForecastWarning("MISSING_EXCHANGE_RATE", code))
                .toList();

        return new ForecastResponse(baseCurrency, startDate, endDate, points, warnings);
    }

    /** Internal KPI 02 audit (S5 — §7; NOT part of the public §6 API). */
    @Transactional(readOnly = true)
    public Kpi02AuditResponse kpi02Audit(LocalDate date) {
        ForecastResponse forecast = forecast(date, date, Map.of());
        BigDecimal forecastTotal = forecast.points().get(0).totalBalance();
        BigDecimal realTotal = realConsolidatedBalance(date);
        BigDecimal differencePercent = realTotal.signum() == 0 ? ZERO
                : forecastTotal.subtract(realTotal).multiply(new BigDecimal("100"))
                        .divide(realTotal, DIVISION_SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
        return new Kpi02AuditResponse(date, forecast.baseCurrency(), forecastTotal, realTotal, differencePercent);
    }

    private BigDecimal realConsolidatedBalance(LocalDate date) {
        BigDecimal total = ZERO;
        for (Account account : accountRepository.findAll()) {
            if (!account.isActive()) {
                continue;
            }
            BigDecimal rate = currencyRepository.findByCode(account.getCurrency().getCode())
                    .map(Currency::getExchangeRateToBase)
                    .orElse(ONE); // same 1:1 fallback as the forecast
            total = total.add(account.getBalance().multiply(rate));
        }
        return total.stripTrailingZeros();
    }

    private void addTransactionImpacts(Map<LocalDate, Map<UUID, BigDecimal>> dayImpacts,
                                       LocalDate date, Transaction tx) {
        Map<UUID, BigDecimal> impacts = dayImpacts.computeIfAbsent(date, d -> new HashMap<>());
        if (tx.getSourceAccount() != null) {
            impacts.merge(tx.getSourceAccount().getId(), tx.getValue().negate(), BigDecimal::add);
        }
        if (tx.getDestinationAccount() != null) {
            BigDecimal credited = tx.getDestinationValue() != null ? tx.getDestinationValue() : tx.getValue();
            impacts.merge(tx.getDestinationAccount().getId(), credited, BigDecimal::add);
        }
    }

    /** Same shape as transaction impacts, but into a per-account accumulator (no date key). */
    private void accumulateImpacts(Map<UUID, BigDecimal> accumulator, Transaction tx) {
        if (tx.getSourceAccount() != null) {
            accumulator.merge(tx.getSourceAccount().getId(), tx.getValue().negate(), BigDecimal::add);
        }
        if (tx.getDestinationAccount() != null) {
            BigDecimal credited = tx.getDestinationValue() != null ? tx.getDestinationValue() : tx.getValue();
            accumulator.merge(tx.getDestinationAccount().getId(), credited, BigDecimal::add);
        }
    }

    /**
     * Template instance impact (Domain 4.6: the instance inherits the template's
     * fields). For cross-currency TRANSFER templates the destination side is
     * converted with the CURRENT rates; a missing rate falls back to 1:1 and is
     * warned (Domain 4.5 — display-only, unlike the 400 at creation).
     */
    private void addTemplateImpacts(Map<LocalDate, Map<UUID, BigDecimal>> dayImpacts,
                                    LocalDate date, RecurringTemplate template,
                                    Map<String, BigDecimal> rateByCode,
                                    Set<String> missingRateCurrencies) {
        Map<UUID, BigDecimal> impacts = dayImpacts.computeIfAbsent(date, d -> new HashMap<>());
        if (template.getSourceAccount() != null) {
            impacts.merge(template.getSourceAccount().getId(), template.getValue().negate(), BigDecimal::add);
        }
        if (template.getDestinationAccount() != null) {
            BigDecimal credited = template.getValue();
            if (template.getType() == TransactionType.TRANSFER
                    && template.getSourceAccount() != null
                    && !template.getSourceAccount().getCurrency().getCode()
                            .equals(template.getDestinationAccount().getCurrency().getCode())) {
                BigDecimal sourceRate = rateByCode.getOrDefault(
                        template.getSourceAccount().getCurrency().getCode(), ONE);
                BigDecimal destinationRate = rateByCode.getOrDefault(
                        template.getDestinationAccount().getCurrency().getCode(), ONE);
                if (rateByCode.get(template.getSourceAccount().getCurrency().getCode()) == null) {
                    missingRateCurrencies.add(template.getSourceAccount().getCurrency().getCode());
                }
                if (rateByCode.get(template.getDestinationAccount().getCurrency().getCode()) == null) {
                    missingRateCurrencies.add(template.getDestinationAccount().getCurrency().getCode());
                }
                credited = template.getValue().multiply(sourceRate)
                        .divide(destinationRate, DIVISION_SCALE, RoundingMode.HALF_UP)
                        .stripTrailingZeros();
            }
            impacts.merge(template.getDestinationAccount().getId(), credited, BigDecimal::add);
        }
    }

    /** Identity for (template, occurrenceDate) — used for skips and simulations. */
    public record OccurrenceKey(UUID templateId, LocalDate date) {
    }
}
