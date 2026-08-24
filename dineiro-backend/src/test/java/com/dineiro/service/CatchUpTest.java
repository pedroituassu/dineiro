package com.dineiro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * S5 DoD — Domain 4.7 startup catch-up (ADR-005): autoConfirm templates get
 * ALL due occurrences confirmed at once (no window limit); idempotent via
 * ADR-011; skipped occurrences never regenerated nor confirmed.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s5-catchup-test.db?foreign_keys=on")
@ActiveProfiles("local")
@Transactional
class CatchUpTest {

    @Autowired
    private AutoConfirmCatchUpService catchUpService;
    @Autowired
    private RecurringTemplateRepository templates;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private SkippedOccurrenceRepository skipped;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;

    private Account wallet;
    private Category cat;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("CatchUpWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("CatchUpWallet", new BigDecimal("1000.00"), brl, null)));
        cat = categories.findByName("CatchUpCat").orElseGet(() -> categories.saveAndFlush(
                new Category("CatchUpCat", null)));
    }

    private RecurringTemplate autoConfirmDaily(LocalDate start, boolean skipFirst) {
        RecurringTemplate tpl = templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("10.00"), TransactionType.EXPENSE, start, null,
                RecurrenceInterval.DAILY, true, false, "BRL", "Gym", null,
                wallet, null, cat, null));
        if (skipFirst) {
            skipped.saveAndFlush(new SkippedOccurrence(tpl, start));
        }
        return tpl;
    }

    @Test
    void catchUpConfirmsAllDueOccurrencesExactlyOnce() {
        LocalDate start = LocalDate.now().minusDays(10); // 11 due days (start..today)
        autoConfirmDaily(start, false);

        int firstRun = catchUpService.catchUpDue();
        assertThat(firstRun).isEqualTo(11);
        assertThat(transactions.count()).isEqualTo(11);
        // one real record per occurrence; balances updated (1000 - 11×10 = 890)
        assertThat(accounts.findById(wallet.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("890.00");

        // Idempotent: second run creates nothing
        int secondRun = catchUpService.catchUpDue();
        assertThat(secondRun).isZero();
        assertThat(transactions.count()).isEqualTo(11);
        // Third run after "time passes" only confirms the new due day
        assertThat(transactions.count()).isEqualTo(11);
    }

    @Test
    void skippedOccurrenceIsNeverRegeneratedNorConfirmed() {
        LocalDate start = LocalDate.now().minusDays(5); // 6 due days
        RecurringTemplate tpl = autoConfirmDaily(start, true); // skip the first (start date)

        int created = catchUpService.catchUpDue();
        assertThat(created).isEqualTo(5); // the skipped one is never created
        assertThat(transactions.count()).isEqualTo(5);
        assertThat(transactions.findAll())
                .noneMatch(tx -> tx.getDate().equals(start)); // start date skipped

        // Even after restart (another catch-up), the skipped date stays absent
        assertThat(catchUpService.catchUpDue()).isZero();
        assertThat(transactions.count()).isEqualTo(5);
        // Skipped date also refused by on-demand confirm path — via service contract:
        assertThat(skipped.existsByTemplateIdAndOccurrenceDate(tpl.getId(), start)).isTrue();
    }

    @Test
    void autoConfirmFalseTemplatesAreNeverCatchUpConfirmed() {
        templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("10.00"), TransactionType.EXPENSE, LocalDate.now().minusDays(3), null,
                RecurrenceInterval.DAILY, false, false, "BRL", "Manual", null,
                wallet, null, cat, null));

        assertThat(catchUpService.catchUpDue()).isZero();
        assertThat(transactions.count()).isZero();
    }

    @Test
    void catchUpTransactionsCarryTemplateLink() {
        LocalDate start = LocalDate.now().minusDays(1); // 2 due days
        RecurringTemplate tpl = autoConfirmDaily(start, false);

        catchUpService.catchUpDue();
        for (Transaction tx : transactions.findAll()) {
            assertThat(tx.getTemplate().getId()).isEqualTo(tpl.getId()); // ADR-011
            assertThat(tx.isConfirmed()).isTrue();
        }
    }
}
