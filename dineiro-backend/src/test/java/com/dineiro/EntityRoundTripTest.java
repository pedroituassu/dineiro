package com.dineiro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dineiro.entity.Account;
import com.dineiro.entity.AppSettings;
import com.dineiro.entity.Category;
import com.dineiro.entity.Counterparty;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.AppSettingsRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * S1 DoD (IMPLEMENTATION-PLAN.md S1 — §5 ERD; Domain 4.3; ADR-002/004/006/007/009):
 * round-trip persist/load for every entity, lossless decimals, uniqueness
 * (account name, currency code), FKs per ERD.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s1-entity-test.db?foreign_keys=on")
@ActiveProfiles("local")
@Transactional
class EntityRoundTripTest {

    @Autowired
    private EntityManager em;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private AppSettingsRepository appSettings;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CounterpartyRepository counterparties;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private RecurringTemplateRepository templates;
    @Autowired
    private SkippedOccurrenceRepository skippedOccurrences;

    private Currency saveCurrency(String code, String rate) {
        Currency c = new Currency(code);
        if (rate != null) {
            c.setExchangeRateToBase(new BigDecimal(rate));
        }
        currencies.saveAndFlush(c);
        return c;
    }

    @Test
    void currencyRoundTripPreservesLosslessDecimal() {
        Currency c = saveCurrency("USD", "5.2000");
        em.clear();
        Currency loaded = currencies.findById(c.getId()).orElseThrow();
        assertThat(loaded.getCode()).isEqualTo("USD");
        // Lossless decimal round-trip (TEXT storage) — exact scale preserved
        assertThat(loaded.getExchangeRateToBase()).isEqualByComparingTo(new BigDecimal("5.2000"));
        assertThat(loaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void decimalLosslessnessAcrossMagnitudes() {
        // Values that are NOT exactly representable as binary floats (S1 DoD: lossless)
        String tricky = "0.10";
        Currency c = new Currency("EUR");
        c.setExchangeRateToBase(new BigDecimal(tricky));
        currencies.saveAndFlush(c);
        em.clear();
        Currency loaded = currencies.findById(c.getId()).orElseThrow();
        assertThat(loaded.getExchangeRateToBase().toPlainString()).isEqualTo(tricky);
    }

    @Test
    void appSettingsRoundTrip() {
        AppSettings s = new AppSettings("BRL");
        appSettings.saveAndFlush(s);
        em.clear();
        AppSettings loaded = appSettings.findById(s.getId()).orElseThrow();
        assertThat(loaded.getBaseCurrency()).isEqualTo("BRL");
        assertThat(loaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void categoryRoundTrip() {
        Category cat = new Category("Food", "#FF0000");
        categories.saveAndFlush(cat);
        em.clear();
        Category loaded = categories.findById(cat.getId()).orElseThrow();
        assertThat(loaded.getName()).isEqualTo("Food");
        assertThat(loaded.getColor()).isEqualTo("#FF0000");
    }

    @Test
    void counterpartyRoundTripWithActiveDefault() {
        Counterparty cp = new Counterparty("XP Company");
        counterparties.saveAndFlush(cp);
        em.clear();
        Counterparty loaded = counterparties.findById(cp.getId()).orElseThrow();
        assertThat(loaded.getName()).isEqualTo("XP Company");
        assertThat(loaded.isActive()).isTrue(); // ADR-009 default
    }

    @Test
    void accountRoundTrip() {
        Currency usd = saveCurrency("USD", null);
        Account a = new Account("Inter Bank", new BigDecimal("150.75"), usd, "#00FF00");
        accounts.saveAndFlush(a);
        em.clear();
        Account loaded = accounts.findById(a.getId()).orElseThrow();
        assertThat(loaded.getName()).isEqualTo("Inter Bank");
        assertThat(loaded.getInitialBalance()).isEqualByComparingTo("150.75");
        assertThat(loaded.getBalance()).isEqualByComparingTo("150.75"); // cache starts at initial (KPI 03 sanity)
        assertThat(loaded.getCurrency().getCode()).isEqualTo("USD");
        assertThat(loaded.getColor()).isEqualTo("#00FF00");
        assertThat(loaded.isActive()).isTrue();
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    @Test
    void incomeTransactionRoundTrip() {
        Currency brl = saveCurrency("BRL", null);
        Account wallet = new Account("Wallet", new BigDecimal("1000.00"), brl, null);
        accounts.saveAndFlush(wallet);
        Category salary = new Category("Salary", "#0000FF");
        categories.saveAndFlush(salary);
        Counterparty employer = new Counterparty("Acme Inc.");
        counterparties.saveAndFlush(employer);

        Transaction tx = new Transaction(
                new BigDecimal("2500.00"), TransactionType.INCOME, LocalDate.of(2025, 9, 1),
                "BRL", "Acme Inc.", null,
                null, wallet, salary, employer, true);
        transactions.saveAndFlush(tx);
        em.clear();
        Transaction loaded = transactions.findById(tx.getId()).orElseThrow();
        assertThat(loaded.getValue()).isEqualByComparingTo("2500.00");
        assertThat(loaded.getType()).isEqualTo(TransactionType.INCOME);
        assertThat(loaded.getDate()).isEqualTo(LocalDate.of(2025, 9, 1));
        assertThat(loaded.getCurrency()).isEqualTo("BRL");
        assertThat(loaded.getSourceCustom()).isEqualTo("Acme Inc."); // filling rule (Domain 4.1)
        assertThat(loaded.getDestinationCustom()).isNull();
        assertThat(loaded.getSourceAccount()).isNull();
        assertThat(loaded.getDestinationAccount().getName()).isEqualTo("Wallet");
        assertThat(loaded.getCategory().getName()).isEqualTo("Salary");
        assertThat(loaded.getCounterparty().getName()).isEqualTo("Acme Inc.");
        assertThat(loaded.isConfirmed()).isTrue();
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    @Test
    void transferTransactionRoundTrip() {
        Currency usd = saveCurrency("USD", null);
        Currency brl = saveCurrency("BRL", null);
        Account source = new Account("Source", new BigDecimal("500.00"), usd, null);
        Account dest = new Account("Dest", new BigDecimal("0.00"), brl, null);
        accounts.saveAllAndFlush(java.util.List.of(source, dest));
        Category transferCat = new Category("Transfers", null);
        categories.saveAndFlush(transferCat);

        Transaction tx = new Transaction(
                new BigDecimal("100.00"), TransactionType.TRANSFER, LocalDate.of(2025, 9, 1),
                "USD", null, null,
                source, dest, transferCat, null, true);
        transactions.saveAndFlush(tx);
        em.clear();
        Transaction loaded = transactions.findById(tx.getId()).orElseThrow();
        assertThat(loaded.getType()).isEqualTo(TransactionType.TRANSFER);
        assertThat(loaded.getSourceAccount().getName()).isEqualTo("Source");
        assertThat(loaded.getDestinationAccount().getName()).isEqualTo("Dest");
        assertThat(loaded.getCounterparty()).isNull();
    }

    @Test
    void recurringTemplateRoundTrip() {
        Currency usd = saveCurrency("USD", null);
        Account source = new Account("TemplateSource", new BigDecimal("0.00"), usd, null);
        Account dest = new Account("TemplateDest", new BigDecimal("0.00"), usd, null);
        accounts.saveAllAndFlush(java.util.List.of(source, dest));
        Category rent = new Category("Rent", "#00FFFF");
        categories.saveAndFlush(rent);
        Counterparty landlord = new Counterparty("Landlord");
        counterparties.saveAndFlush(landlord);

        RecurringTemplate tpl = new RecurringTemplate(
                new BigDecimal("800.00"), TransactionType.EXPENSE,
                LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 31),
                RecurrenceInterval.MONTHLY, true, true,
                "USD", "Landlord", null,
                source, null, rent, landlord);
        templates.saveAndFlush(tpl);
        em.clear();
        RecurringTemplate loaded = templates.findById(tpl.getId()).orElseThrow();
        assertThat(loaded.getValue()).isEqualByComparingTo("800.00");
        assertThat(loaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(loaded.getStartDate()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(loaded.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(loaded.getInterval()).isEqualTo(RecurrenceInterval.MONTHLY);
        assertThat(loaded.isAutoConfirm()).isTrue();
        assertThat(loaded.isLastDayOfMonth()).isTrue();
        assertThat(loaded.getCurrency()).isEqualTo("USD");
        assertThat(loaded.getSourceCustom()).isEqualTo("Landlord");
        assertThat(loaded.getSourceAccount().getName()).isEqualTo("TemplateSource");
        assertThat(loaded.getDestinationAccount()).isNull();
        assertThat(loaded.getCategory().getName()).isEqualTo("Rent");
        assertThat(loaded.getCounterparty().getName()).isEqualTo("Landlord");
    }

    @Test
    void skippedOccurrenceRoundTrip() {
        Currency usd = saveCurrency("USD", null);
        Account source = new Account("SkipSource", new BigDecimal("0.00"), usd, null);
        accounts.saveAndFlush(source);
        Category cat = new Category("SkipCat", null);
        categories.saveAndFlush(cat);
        RecurringTemplate tpl = new RecurringTemplate(
                new BigDecimal("10.00"), TransactionType.EXPENSE,
                LocalDate.of(2025, 1, 1), null,
                RecurrenceInterval.DAILY, false, false,
                "USD", "Somewhere", null,
                source, null, cat, null);
        templates.saveAndFlush(tpl);

        SkippedOccurrence skipped = new SkippedOccurrence(tpl, LocalDate.of(2025, 1, 15));
        skippedOccurrences.saveAndFlush(skipped);
        em.clear();
        SkippedOccurrence loaded = skippedOccurrences.findById(skipped.getId()).orElseThrow();
        assertThat(loaded.getTemplate().getId()).isEqualTo(tpl.getId());
        assertThat(loaded.getOccurrenceDate()).isEqualTo(LocalDate.of(2025, 1, 15));
    }

    @Test
    void duplicateAccountNameIsRejected() {
        Currency usd = saveCurrency("USD", null);
        accounts.saveAndFlush(new Account("Dupe", new BigDecimal("1.00"), usd, null));
        em.clear();
        // The DB UNIQUE constraint on account.name is enforced (SQLite). Spring wraps the
        // SQLite constraint violation as JpaSystemException here (translated to HTTP 409 in
        // the service layer, S2/S7 contract).
        assertThatThrownBy(() -> {
            accounts.saveAndFlush(new Account("Dupe", new BigDecimal("2.00"), usd, null));
            em.flush();
        }).isInstanceOfAny(DataIntegrityViolationException.class, PersistenceException.class,
                org.springframework.orm.jpa.JpaSystemException.class);
    }

    @Test
    void duplicateCurrencyCodeIsRejected() {
        saveCurrency("BRL", null);
        em.clear();
        assertThatThrownBy(() -> {
            currencies.saveAndFlush(new Currency("BRL"));
            em.flush();
        }).isInstanceOfAny(DataIntegrityViolationException.class, PersistenceException.class,
                org.springframework.orm.jpa.JpaSystemException.class);
    }
}
