package com.dineiro.service;

import com.dineiro.dto.AccountRequest;
import com.dineiro.dto.AccountResponse;
import com.dineiro.dto.PageResponse;
import com.dineiro.dto.RecalcResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.Transaction;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account management (S2 — FR01; Domain 4.4, 4.9; KPI 03 sanity).
 *
 * <ul>
 *   <li>Unique account name → 409 {@code DUPLICATE_NAME} (spec §6 example).</li>
 *   <li>Currency implicitly created on first use with a null rate (Domain 4.4 rule 5).</li>
 *   <li>Changing {@code initial_balance} triggers recalculation (Domain 4.3 rule 3;
 *       placeholder engine until S3).</li>
 * </ul>
 */
@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final CurrencyRepository currencyRepository;
    private final TransactionRepository transactionRepository;
    private final RecurringTemplateRepository templateRepository;
    private final SkippedOccurrenceRepository skippedOccurrenceRepository;
    private final BalanceRecalculationService balanceRecalculationService;
    private final SettingsService settingsService;

    public AccountService(AccountRepository accountRepository,
                          CurrencyRepository currencyRepository,
                          TransactionRepository transactionRepository,
                          RecurringTemplateRepository templateRepository,
                          SkippedOccurrenceRepository skippedOccurrenceRepository,
                          BalanceRecalculationService balanceRecalculationService,
                          SettingsService settingsService) {
        this.accountRepository = accountRepository;
        this.currencyRepository = currencyRepository;
        this.transactionRepository = transactionRepository;
        this.templateRepository = templateRepository;
        this.skippedOccurrenceRepository = skippedOccurrenceRepository;
        this.balanceRecalculationService = balanceRecalculationService;
        this.settingsService = settingsService;
    }

    @Transactional
    public AccountResponse create(AccountRequest request) {
        if (accountRepository.existsByName(request.name())) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                    "Account name already exists.", "name");
        }
        Account account = new Account(request.name(), request.initialBalance(),
                ensureCurrency(request.currency()), request.color());
        accountRepository.save(account);
        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> list(boolean includeInactive, Pageable pageable) {
        Page<Account> page = includeInactive
                ? accountRepository.findAll(pageable)
                : accountRepository.findAllByActive(true, pageable);
        return new PageResponse<>(
                page.getContent().stream().map(this::toResponse).toList(),
                page.getNumber() + 1,
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AccountResponse get(UUID id) {
        return toResponse(requireAccount(id));
    }

    @Transactional
    public AccountResponse update(UUID id, AccountRequest request) {
        Account account = requireAccount(id);
        accountRepository.findByName(request.name())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                            "Account name already exists.", "name");
                });
        account.setName(request.name());
        account.setColor(request.color());
        account.setCurrency(ensureCurrency(request.currency()));
        if (account.getInitialBalance().compareTo(request.initialBalance()) != 0) {
            account.setInitialBalance(request.initialBalance());
            balanceRecalculationService.recalculate(account); // Domain 4.3 rule 3
        }
        accountRepository.save(account);
        return toResponse(account);
    }

    @Transactional
    public RecalcResponse recalcAll() {
        List<Account> all = balanceRecalculationService.recalculateAllAccounts(); // Domain 4.3 rule 7 (audit)
        return new RecalcResponse(all.size(), all.stream()
                .map(a -> new RecalcResponse.RecalcAccount(a.getId(), a.getName(), a.getBalance()))
                .toList());
    }

    /**
     * Domain 4.9.2 (S6): account deletion.
     * <ul>
     *   <li>No transaction history → direct PHYSICAL deletion (recurring
     *       templates referencing the account are also removed — see below).</li>
     *   <li>With history → {@code mode} is REQUIRED (4.9.5: never silent):
     *       {@code logical} (inactive: hidden from lists/charts/forecast/totals,
     *       data + balance kept, includeInactive restores) or {@code physical}
     *       (account + ALL its transactions deleted; balances of the OTHER
     *       affected accounts recalculated from zero).</li>
     * </ul>
     *
     * <p><b>Template cascade (FR01.2 review fix):</b> recurring templates that
     * reference the account as source or destination cannot survive without it
     * (their occurrences would reference a deleted wallet), and the SQLite FK
     * constraint would surface as an error. Physical deletion therefore removes
     * them too — together with their generated transactions and skipped
     * occurrences — atomically, and recalculates every other affected account.
     * The FK error never reaches the client.</p>
     */
    @Transactional
    public void delete(UUID id, String mode) {
        Account account = requireAccount(id);
        boolean hasHistory = transactionRepository.existsImpacting(id);
        if (!hasHistory) {
            deleteReferencingTemplates(id);
            accountRepository.delete(account);
            return;
        }
        if (mode == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DELETE_MODE_REQUIRED",
                    "Account has transaction history; choose mode=logical or mode=physical.",
                    "mode");
        }
        if (mode.equals("logical")) {
            account.setActive(false); // 4.9.2 logical: disappears from lists/charts/forecast
            accountRepository.save(account);
            return;
        }
        if (mode.equals("physical")) {
            List<Transaction> impacting = transactionRepository.findBySourceAccountIdOrDestinationAccountId(id);
            java.util.LinkedHashSet<UUID> otherAffected = new java.util.LinkedHashSet<>();
            for (Transaction tx : impacting) {
                collectOtherAffected(tx, id, otherAffected);
            }
            transactionRepository.deleteAll(impacting);
            deleteReferencingTemplates(id, otherAffected);
            accountRepository.delete(account);
            for (UUID otherId : otherAffected) {
                balanceRecalculationService.recalculate(requireAccount(otherId));
            }
            return;
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DELETE_MODE",
                "mode must be 'logical' or 'physical'.", "mode");
    }

    /** Templates referencing the account (no-history direct delete path). */
    private void deleteReferencingTemplates(UUID accountId) {
        deleteReferencingTemplates(accountId, new java.util.LinkedHashSet<>());
    }

    /**
     * Removes templates referencing the account plus their generated transactions
     * and skipped occurrences; other affected accounts are collected for recalc.
     */
    private void deleteReferencingTemplates(UUID accountId, java.util.Set<UUID> otherAffected) {
        for (RecurringTemplate template : templateRepository.findBySourceAccountIdOrDestinationAccountId(accountId)) {
            List<Transaction> generated = transactionRepository.findByTemplateId(template.getId());
            for (Transaction tx : generated) {
                collectOtherAffected(tx, accountId, otherAffected);
            }
            transactionRepository.deleteAll(generated);
            skippedOccurrenceRepository.deleteByTemplateId(template.getId());
            templateRepository.delete(template);
        }
    }

    private void collectOtherAffected(Transaction tx, UUID deletedAccountId, java.util.Set<UUID> otherAffected) {
        if (tx.getSourceAccount() != null && !deletedAccountId.equals(tx.getSourceAccount().getId())) {
            otherAffected.add(tx.getSourceAccount().getId());
        }
        if (tx.getDestinationAccount() != null && !deletedAccountId.equals(tx.getDestinationAccount().getId())) {
            otherAffected.add(tx.getDestinationAccount().getId());
        }
    }

    private Account requireAccount(UUID id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND",
                        "Account not found."));
    }

    /**
     * Domain 4.4 rule 5: a new currency is created implicitly on first use,
     * with a null rate (yellow alert in forecast, 400 on transfers).
     * Codes are normalized to ISO 4217 uppercase.
     * ADR-015: the CURRENT base currency is exempt — its rate is always 1
     * (defined automatically, never null), so a base-currency account never
     * triggers the missing-rate alert.
     */
    private Currency ensureCurrency(String code) {
        String normalized = code.trim().toUpperCase(java.util.Locale.ROOT);
        Currency currency = currencyRepository.findByCode(normalized)
                .orElseGet(() -> currencyRepository.save(new Currency(normalized)));
        if (settingsService.currentBaseCurrency().equals(normalized)
                && (currency.getExchangeRateToBase() == null
                || currency.getExchangeRateToBase().compareTo(java.math.BigDecimal.ONE) != 0)) {
            currency.setExchangeRateToBase(java.math.BigDecimal.ONE);
            currencyRepository.save(currency);
        }
        return currency;
    }

    private AccountResponse toResponse(Account account) {
        return new AccountResponse(account.getId(), account.getName(), account.getBalance(),
                account.getInitialBalance(), account.getCurrency().getCode(),
                account.getColor(), account.isActive(), account.getCreatedAt());
    }
}
