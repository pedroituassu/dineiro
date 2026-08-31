package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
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
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Review-fix regression — Domain 4.9.2 / FR01.2: the SQLite FK constraint must
 * NEVER surface when physically deleting an account. Recurring templates that
 * reference the account (source/destination) cannot survive without it, so they
 * are removed with their generated transactions and skipped occurrences, in the
 * SAME DB transaction, and the OTHER affected accounts are recalculated.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-domain492-account-template-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Domain492AccountPhysicalDeleteWithTemplateTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private RecurringTemplateRepository templates;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private SkippedOccurrenceRepository skipped;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        catId = categories.findByName("CascadeCat").orElseGet(() -> categories.saveAndFlush(
                new Category("CascadeCat", null))).getId();
    }

    private UUID createAccount(String name, String initial) throws Exception {
        String created = mockMvc.perform(post("/api/accounts").contentType(JSON)
                        .content("{\"name\":\"" + name + "\",\"initialBalance\":\"" + initial
                                + "\",\"currency\":\"BRL\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    @Test
    void physicalDeleteWithReferencingTemplateNeverSurfacesFkError() throws Exception {
        UUID source = createAccount("TplSource", "1000.00");
        UUID dest = createAccount("TplDest", "0.00");

        // Template referencing the account (EXPENSE out of source) with a confirmed
        // occurrence (generated transaction) and a skipped occurrence.
        Account sourceAccount = accounts.findById(source).orElseThrow();
        Account destAccount = accounts.findById(dest).orElseThrow();
        RecurringTemplate tpl = templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("100.00"), TransactionType.EXPENSE, LocalDate.now().minusDays(2), null,
                RecurrenceInterval.DAILY, false, false, "BRL", null, "Store",
                sourceAccount, null, categories.findById(catId).orElseThrow(), null));
        Transaction generated = transactions.saveAndFlush(new Transaction(
                new BigDecimal("100.00"), TransactionType.EXPENSE, LocalDate.now().minusDays(2),
                "BRL", null, "Store", sourceAccount, null,
                categories.findById(catId).orElseThrow(), null, true));
        generated.setTemplate(tpl);
        transactions.saveAndFlush(generated);
        skipped.saveAndFlush(new com.dineiro.entity.SkippedOccurrence(tpl, LocalDate.now().minusDays(1)));
        // A transfer touches dest too — dest must be recalculated after the cascade.
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"TRANSFER\",\"value\":\"50.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"sourceAccountId\":\"" + source
                                + "\",\"destinationAccountId\":\"" + dest + "\"}"))
                .andExpect(status().isCreated());
        assertThat(accounts.findById(dest).orElseThrow().getBalance()).isEqualByComparingTo("50.00");

        // Physical delete of the account WITH a referencing template: must be 204 (no FK error)
        mockMvc.perform(delete("/api/accounts/" + source).param("mode", "physical"))
                .andExpect(status().isNoContent());

        assertThat(accounts.findById(source)).isEmpty();
        assertThat(templates.count()).isZero();                      // referencing template removed
        assertThat(transactions.findAll()).noneMatch(t -> t.getTemplate() != null
                && t.getTemplate().getId().equals(tpl.getId()));     // generated tx removed
        assertThat(transactions.count()).isZero();                   // transfer referencing source gone too
        // Dest recalculated from zero: its only impact was the transfer (+50) which is gone
        assertThat(accounts.findById(dest).orElseThrow().getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void directDeleteWithoutTransactionsButWithTemplateAlsoCascades() throws Exception {
        // No transaction history → direct physical deletion (4.9.2), but a template
        // references the account: the FK must not surface; the template is removed.
        UUID wallet = createAccount("OnlyTpl", "100.00");
        Account account = accounts.findById(wallet).orElseThrow();
        templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("10.00"), TransactionType.EXPENSE, LocalDate.now(), null,
                RecurrenceInterval.MONTHLY, true, false, "BRL", null, "Store",
                account, null, categories.findById(catId).orElseThrow(), null));

        mockMvc.perform(delete("/api/accounts/" + wallet))
                .andExpect(status().isNoContent());

        assertThat(accounts.findById(wallet)).isEmpty();
        assertThat(templates.count()).isZero();
    }
}
