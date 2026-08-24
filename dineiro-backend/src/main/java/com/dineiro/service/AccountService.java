package com.dineiro.service;

import com.dineiro.dto.AccountRequest;
import com.dineiro.dto.AccountResponse;
import com.dineiro.dto.PageResponse;
import com.dineiro.dto.RecalcResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Currency;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CurrencyRepository;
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
    private final BalanceRecalculationService balanceRecalculationService;

    public AccountService(AccountRepository accountRepository,
                          CurrencyRepository currencyRepository,
                          BalanceRecalculationService balanceRecalculationService) {
        this.accountRepository = accountRepository;
        this.currencyRepository = currencyRepository;
        this.balanceRecalculationService = balanceRecalculationService;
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

    private Account requireAccount(UUID id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND",
                        "Account not found."));
    }

    /**
     * Domain 4.4 rule 5: a new currency is created implicitly on first use,
     * with a null rate (yellow alert in forecast, 400 on transfers).
     * Codes are normalized to ISO 4217 uppercase.
     */
    private Currency ensureCurrency(String code) {
        String normalized = code.trim().toUpperCase(java.util.Locale.ROOT);
        return currencyRepository.findByCode(normalized)
                .orElseGet(() -> currencyRepository.save(new Currency(normalized)));
    }

    private AccountResponse toResponse(Account account) {
        return new AccountResponse(account.getId(), account.getName(), account.getBalance(),
                account.getInitialBalance(), account.getCurrency().getCode(),
                account.getColor(), account.isActive(), account.getCreatedAt());
    }
}
