package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.repository.AccountRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-account balance recalculation (S2 — Domain 4.3, ADR-007).
 *
 * <p><b>PLACEHOLDER for S2:</b> with zero transactions, the formula
 * {@code balance = initial_balance + Σ confirmed movements} reduces to
 * {@code balance = initial_balance}. The full from-zero movement-sum engine
 * (union of affected accounts on edit, atomicity, confirmed-only with
 * {@code date <= today}) lands in S3 — Domain 4.2/4.3, KPI 03.</p>
 */
@Service
public class BalanceRecalculationService {

    private final AccountRepository accountRepository;

    public BalanceRecalculationService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public void recalculate(Account account) {
        // S3 replaces this with the full movement sum (Domain 4.2).
        account.setBalance(account.getInitialBalance());
    }

    @Transactional
    public List<Account> recalculateAll() {
        List<Account> all = accountRepository.findAll();
        all.forEach(this::recalculate);
        accountRepository.saveAll(all);
        return all;
    }
}
