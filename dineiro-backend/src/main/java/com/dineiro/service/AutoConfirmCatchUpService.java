package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.Transaction;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Domain 4.7 automatic confirmation — CATCH-UP AT STARTUP (ADR-005):
 * templates with {@code autoConfirm = true} get their due occurrences
 * (date &lt;= today) materialized as real confirmed transactions.
 *
 * <p>Idempotent: an occurrence already confirmed (a confirmed transaction with
 * {@code template_id} + date — ADR-011) is never recreated. Skipped occurrences
 * (SKIPPED_OCCURRENCE) are never generated nor confirmed (Domain 4.9.4). There
 * is NO window limit: every occurrence due since the last run is confirmed.</p>
 */
@Service
public class AutoConfirmCatchUpService {

    private final RecurringTemplateRepository templateRepository;
    private final TransactionRepository transactionRepository;
    private final SkippedOccurrenceRepository skippedOccurrenceRepository;
    private final AccountRepository accountRepository;
    private final OccurrenceGenerator occurrenceGenerator;
    private final GeneratedTransactionFactory generatedTransactionFactory;
    private final BalanceRecalculationService balanceRecalculationService;

    public AutoConfirmCatchUpService(RecurringTemplateRepository templateRepository,
                                     TransactionRepository transactionRepository,
                                     SkippedOccurrenceRepository skippedOccurrenceRepository,
                                     AccountRepository accountRepository,
                                     OccurrenceGenerator occurrenceGenerator,
                                     GeneratedTransactionFactory generatedTransactionFactory,
                                     BalanceRecalculationService balanceRecalculationService) {
        this.templateRepository = templateRepository;
        this.transactionRepository = transactionRepository;
        this.skippedOccurrenceRepository = skippedOccurrenceRepository;
        this.accountRepository = accountRepository;
        this.occurrenceGenerator = occurrenceGenerator;
        this.generatedTransactionFactory = generatedTransactionFactory;
        this.balanceRecalculationService = balanceRecalculationService;
    }

    @Transactional
    public int catchUpDue() {
        LocalDate today = LocalDate.now();
        int created = 0;
        for (RecurringTemplate template : templateRepository.findAll()) {
            if (!template.isAutoConfirm()) {
                continue;
            }
            for (LocalDate occurrence : occurrenceGenerator.occurrences(template,
                    template.getStartDate(), today)) {
                if (skippedOccurrenceRepository.existsByTemplateIdAndOccurrenceDate(
                        template.getId(), occurrence)) {
                    continue; // never regenerate nor confirm (Domain 4.9.4)
                }
                if (transactionRepository.existsByTemplateIdAndDateAndIsConfirmedTrue(
                        template.getId(), occurrence)) {
                    continue; // idempotent (ADR-011)
                }
                Transaction tx = generatedTransactionFactory.create(template, occurrence);
                transactionRepository.save(tx);
                recalcAffected(template);
                created++;
            }
        }
        return created;
    }

    private void recalcAffected(RecurringTemplate template) {
        // Load the MANAGED accounts (template associations may be lazy proxies —
        // the balance cache must be set on a real entity)
        Account[] affected = {template.getSourceAccount(), template.getDestinationAccount()};
        for (Account account : affected) {
            if (account != null) {
                balanceRecalculationService.recalculate(
                        accountRepository.findById(account.getId()).orElseThrow());
            }
        }
    }
}
