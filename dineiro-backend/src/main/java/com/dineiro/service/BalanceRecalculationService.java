package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.entity.Transaction;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-account balance recalculation (S3 — Domain 4.2/4.3, ADR-007, KPI 03).
 *
 * <p><b>From-zero, never incremental:</b></p>
 * <pre>
 * balance(account) = initial_balance(account) + Σ impacts of CONFIRMED transactions with date &lt;= today
 *   INCOME   → +value                     (destination account)
 *   EXPENSE  → −value                     (source account)
 *   TRANSFER → −value (source) and +destination_value (destination, ADR-010)
 * </pre>
 * Future or unconfirmed transactions never enter (Domain 4.2/4.3 rule 1).
 * The destination side of a transfer is the PERSISTED converted amount
 * (ADR-010), so the sum is deterministic even after rate changes.
 */
@Service
public class BalanceRecalculationService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public BalanceRecalculationService(AccountRepository accountRepository,
                                       TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public void recalculate(Account account) {
        List<Transaction> impacting = transactionRepository
                .findConfirmedImpacting(account.getId(), LocalDate.now());
        BigDecimal sum = BigDecimal.ZERO;
        for (Transaction tx : impacting) {
            if (tx.getSourceAccount() != null && account.getId().equals(tx.getSourceAccount().getId())) {
                sum = sum.subtract(tx.getValue());
            }
            if (tx.getDestinationAccount() != null && account.getId().equals(tx.getDestinationAccount().getId())) {
                BigDecimal credited = tx.getDestinationValue() != null ? tx.getDestinationValue() : tx.getValue();
                sum = sum.add(credited);
            }
        }
        account.setBalance(account.getInitialBalance().add(sum));
    }

    @Transactional
    public void recalculateAll(Collection<Account> accounts) {
        accounts.forEach(this::recalculate);
        accountRepository.saveAll(accounts);
    }

    @Transactional
    public List<Account> recalculateAllAccounts() {
        List<Account> all = accountRepository.findAll();
        all.forEach(this::recalculate);
        accountRepository.saveAll(all);
        return all;
    }
}
