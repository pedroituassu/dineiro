package com.dineiro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dineiro.dto.TransactionRequest;
import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * KPI 03 HARD GATE (S3 — Domain 4.2/4.3, ADR-007/010): for each account the
 * persisted balance must equal
 * {@code initial_balance + Σ impacts of confirmed transactions with date <= today},
 * with ZERO divergence, computed by an INDEPENDENT formula in the test.
 * Transfers are net-zero on totals; edits recalculate the union of affected
 * accounts; future/unconfirmed transactions never enter.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s3-kpi03-test.db?foreign_keys=on")
@ActiveProfiles("local")
class BalanceIntegrityKpi03Test {

    @Autowired
    private TransactionService transactions;
    @Autowired
    private AccountService accountsService;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private TransactionRepository transactionRepository;

    private UUID brlId;
    private UUID usdId;
    private UUID aId; // BRL wallet, initial 1000.00
    private UUID bId; // USD wallet, initial 0.00
    private UUID cId; // BRL wallet, initial 500.00
    private UUID catId;

    private final LocalDate today = LocalDate.now();
    private final LocalDate future = today.plusDays(30);
    private final LocalDate past = today.minusDays(10);

    @BeforeEach
    void setUp() {
        Currency brl = new Currency("BRL");
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        Currency usd = new Currency("USD");
        usd.setExchangeRateToBase(new BigDecimal("5.20"));
        currencies.saveAndFlush(usd);
        catId = categories.saveAndFlush(new Category("KPI", null)).getId();
        aId = accounts.saveAndFlush(new Account("A", new BigDecimal("1000.00"), brl, null)).getId();
        bId = accounts.saveAndFlush(new Account("B", new BigDecimal("0.00"), usd, null)).getId();
        cId = accounts.saveAndFlush(new Account("C", new BigDecimal("500.00"), brl, null)).getId();
    }

    private void income(UUID dest, String value, LocalDate date) {
        transactions.create(new TransactionRequest(TransactionRequest.TransactionTypeDto.INCOME,
                new BigDecimal(value), null, date, catId, null, null, dest, "X", null, null));
    }

    private void expense(UUID source, String value, LocalDate date) {
        transactions.create(new TransactionRequest(TransactionRequest.TransactionTypeDto.EXPENSE,
                new BigDecimal(value), null, date, catId, null, source, null, null, "Y", null));
    }

    private void transfer(UUID from, UUID to, String value, LocalDate date) {
        transactions.create(new TransactionRequest(TransactionRequest.TransactionTypeDto.TRANSFER,
                new BigDecimal(value), null, date, catId, null, from, to, null, null, null));
    }

    /** Independent formula (Domain 4.2) — computed from raw entities, NOT the cache. */
    private BigDecimal formula(UUID accountId, BigDecimal initialBalance) {
        BigDecimal sum = initialBalance;
        List<Transaction> impacting = transactionRepository.findConfirmedImpacting(accountId, today);
        for (Transaction tx : impacting) {
            if (tx.getSourceAccount() != null && accountId.equals(tx.getSourceAccount().getId())) {
                sum = sum.subtract(tx.getValue());
            }
            if (tx.getDestinationAccount() != null && accountId.equals(tx.getDestinationAccount().getId())) {
                BigDecimal credited = tx.getDestinationValue() != null ? tx.getDestinationValue() : tx.getValue();
                sum = sum.add(credited);
            }
        }
        return sum;
    }

    private void assertZeroDivergence(UUID accountId, BigDecimal initialBalance) {
        Account account = accounts.findById(accountId).orElseThrow();
        BigDecimal expected = formula(accountId, initialBalance);
        assertThat(account.getBalance())
                .as("KPI 03: persisted balance == formula for account %s", accountId)
                .isEqualByComparingTo(expected);
    }

    @Test
    @Transactional
    void kpi03FullScenarioZeroDivergence() {
        income(aId, "500.00", today);          // A: 1000 + 500 = 1500
        expense(aId, "100.00", today);         // A: 1500 - 100 = 1400
        transfer(bId, aId, "100.00", today);   // B: 0 - 100 = -100 (USD); A: 1400 + 520 (converted) = 1920
        income(aId, "300.00", future);         // future: NOT in balance
        expense(aId, "50.00", past);           // past: 1920 - 50 = 1870

        assertZeroDivergence(aId, new BigDecimal("1000.00"));
        assertZeroDivergence(bId, new BigDecimal("0.00"));
        assertZeroDivergence(cId, new BigDecimal("500.00"));

        // Transfers are net-zero on the consolidated total (in base BRL):
        // A 1870 + B -100 USD × 5.2 = -520 BRL + C 500 = 1850 BRL
        BigDecimal totalBRL = accounts.findById(aId).orElseThrow().getBalance()
                .add(accounts.findById(bId).orElseThrow().getBalance()
                        .multiply(new BigDecimal("5.20")))
                .add(accounts.findById(cId).orElseThrow().getBalance());
        // Same total WITHOUT the transfer (A 1350 + B 0 + C 500 = 1850):
        BigDecimal expectedNoTransfer = new BigDecimal("1000.00")
                .add(new BigDecimal("500.00")).subtract(new BigDecimal("100.00"))
                .subtract(new BigDecimal("50.00"))
                .add(new BigDecimal("500.00"));
        assertThat(totalBRL).isEqualByComparingTo(expectedNoTransfer);
    }

    @Test
    @Transactional
    void editChangesAccountRecalculatesUnion() {
        expense(aId, "100.00", today);   // A: 900
        Transaction tx = transactionRepository.findAll().get(0);

        // Move the expense from A to C: union {A, C} recalculated
        transactions.update(tx.getId(), new TransactionRequest(
                TransactionRequest.TransactionTypeDto.EXPENSE, new BigDecimal("100.00"),
                null, today, catId, null, cId, null, null, "Y", null));

        assertZeroDivergence(aId, new BigDecimal("1000.00")); // back to initial
        assertZeroDivergence(cId, new BigDecimal("500.00"));  // 500 - 100 = 400
    }

    @Test
    @Transactional
    void editTypeChangeExpenseToTransferRecalculatesThreeAccounts() {
        expense(aId, "100.00", today);   // A: 900
        Transaction tx = transactionRepository.findAll().get(0);

        // EXPENSE on A -> TRANSFER A->C: union {A, C} (old A source + new both)
        transactions.update(tx.getId(), new TransactionRequest(
                TransactionRequest.TransactionTypeDto.TRANSFER, new BigDecimal("100.00"),
                null, today, catId, null, aId, cId, null, null, null));

        assertZeroDivergence(aId, new BigDecimal("1000.00")); // 1000 - 100
        assertZeroDivergence(cId, new BigDecimal("500.00"));  // 500 + 100
    }

    @Test
    @Transactional
    void editDatePastToFutureRemovesFromBalance() {
        expense(aId, "100.00", past);    // A: 900
        Transaction tx = transactionRepository.findAll().get(0);

        transactions.update(tx.getId(), new TransactionRequest(
                TransactionRequest.TransactionTypeDto.EXPENSE, new BigDecimal("100.00"),
                null, future, catId, null, aId, null, null, "Y", null));

        // Future confirmed transactions are NOT in the balance (Domain 4.3 rule 1)
        assertZeroDivergence(aId, new BigDecimal("1000.00"));
    }

    @Test
    @Transactional
    void editValueChangeRecalculatesAffectedAccount() {
        expense(aId, "100.00", today);   // A: 900
        Transaction tx = transactionRepository.findAll().get(0);

        // Value change: 100 -> 150 (Domain 4.3 rule 3)
        transactions.update(tx.getId(), new TransactionRequest(
                TransactionRequest.TransactionTypeDto.EXPENSE, new BigDecimal("150.00"),
                null, today, catId, null, aId, null, null, "Y", null));

        assertZeroDivergence(aId, new BigDecimal("1000.00")); // 1000 - 150 = 850
        Account a = accounts.findById(aId).orElseThrow();
        assertThat(a.getBalance()).isEqualByComparingTo("850.00");
    }

    @Test
    @Transactional
    void unconfirmedAndFutureTransactionsNeverEnterBalance() {
        // Unconfirmed (via repository — the API always confirms)
        Account a = accounts.findById(aId).orElseThrow();
        Category cat = categories.findById(catId).orElseThrow();
        transactionRepository.saveAndFlush(new Transaction(
                new BigDecimal("999.00"), TransactionType.EXPENSE, past, "BRL",
                null, null, a, null, cat, null, false)); // isConfirmed = false

        // Confirmed but future
        transactionRepository.saveAndFlush(new Transaction(
                new BigDecimal("888.00"), TransactionType.EXPENSE, future, "BRL",
                null, null, a, null, cat, null, true));

        assertZeroDivergence(aId, new BigDecimal("1000.00"));
    }

    @Test
    @Transactional
    void deleteRecalculatesAffectedAccounts() {
        transfer(bId, aId, "100.00", today); // A: +520, B: -100
        Transaction tx = transactionRepository.findAll().get(0);
        transactions.delete(tx.getId());

        assertZeroDivergence(aId, new BigDecimal("1000.00"));
        assertZeroDivergence(bId, new BigDecimal("0.00"));
    }

    @Test
    @Transactional
    void auditRecalcKeepsZeroDivergence() {
        income(aId, "777.00", today);
        transfer(bId, aId, "50.00", today);
        // Force a stale balance to prove the audit endpoint fixes it
        Account a = accounts.findById(aId).orElseThrow();
        a.setBalance(new BigDecimal("-1.00"));
        accounts.saveAndFlush(a);

        // Domain 4.3 rule 7: GET /api/accounts/recalc recalculates all from zero
        accountsService.recalcAll();

        assertZeroDivergence(aId, new BigDecimal("1000.00"));
        assertZeroDivergence(bId, new BigDecimal("0.00"));
    }
}
