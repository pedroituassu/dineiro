package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import com.dineiro.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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
 * S4 DoD — FR04 + Domain 4.9.1: default "Other" category created on first use
 * and never deletable; deleting a category reassigns transactions AND
 * recurring templates to "Other" without deleting anything; balances unchanged.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s4-category-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class CategoryApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private RecurringTemplateRepository templates;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CurrencyRepository currencies;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID wallet;
    private UUID otherId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("Wallet")
                .orElseGet(() -> accounts.saveAndFlush(new Account("Wallet", new BigDecimal("1000.00"), brl, null)))
                .getId();
        // "Other" is created at context startup (DefaultCategoryInitializer)
        otherId = categories.findByName("Other").orElseThrow().getId();
    }

    @Test
    void defaultOtherCategoryExistsFromFirstUse() throws Exception {
        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Other')]").exists());
    }

    @Test
    void createListAndUpdateCategory() throws Exception {
        mockMvc.perform(post("/api/categories").contentType(JSON)
                        .content("{\"name\":\"Food\",\"color\":\"#FF0000\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Food"))
                .andExpect(jsonPath("$.color").value("#FF0000"));

        mockMvc.perform(get("/api/categories"))
                .andExpect(jsonPath("$[?(@.name == 'Food')]").exists());

        String created = mockMvc.perform(post("/api/categories").contentType(JSON)
                        .content("{\"name\":\"Rename Me\",\"color\":null}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(put("/api/categories/" + id).contentType(JSON)
                        .content("{\"name\":\"Renamed\",\"color\":\"#00FF00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));
    }

    @Test
    void duplicateCategoryNameReturns409() throws Exception {
        mockMvc.perform(post("/api/categories").contentType(JSON)
                        .content("{\"name\":\"Dupe Cat\",\"color\":null}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/categories").contentType(JSON)
                        .content("{\"name\":\"Dupe Cat\",\"color\":null}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NAME"))
                .andExpect(jsonPath("$.field").value("name"));
    }

    @Test
    void defaultOtherCannotBeDeletedOrRenamed() throws Exception {
        mockMvc.perform(delete("/api/categories/" + otherId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEFAULT_CATEGORY_PROTECTED"));

        mockMvc.perform(put("/api/categories/" + otherId).contentType(JSON)
                        .content("{\"name\":\"Not Other\",\"color\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DEFAULT_CATEGORY_PROTECTED"));
    }

    @Test
    void deleteCategoryReassignsTransactionsAndTemplatesToOther() throws Exception {
        // A category with a transaction and a recurring template
        Category tmp = categories.saveAndFlush(new Category("Tmp", null));
        Account wallet = accounts.findById(this.wallet).orElseThrow();
        Transaction tx = new Transaction(new BigDecimal("150.00"), TransactionType.EXPENSE,
                LocalDate.now(), "BRL", null, "Store", wallet, null, tmp, null, true);
        transactions.saveAndFlush(tx);
        RecurringTemplate tpl = new RecurringTemplate(new BigDecimal("10.00"), TransactionType.EXPENSE,
                LocalDate.now(), null, RecurrenceInterval.MONTHLY, false, false,
                "BRL", "Store", null, wallet, null, tmp, null);
        templates.saveAndFlush(tpl);
        BigDecimal balanceBefore = accounts.findById(wallet.getId()).orElseThrow().getBalance();

        mockMvc.perform(delete("/api/categories/" + tmp.getId()))
                .andExpect(status().isNoContent());

        // No transaction/template deleted; both reassigned to "Other"
        assertThat(transactions.count()).isEqualTo(1);
        assertThat(templates.count()).isEqualTo(1);
        Transaction reloadedTx = transactions.findById(tx.getId()).orElseThrow();
        assertThat(reloadedTx.getCategory().getName()).isEqualTo("Other");
        RecurringTemplate reloadedTpl = templates.findById(tpl.getId()).orElseThrow();
        assertThat(reloadedTpl.getCategory().getName()).isEqualTo("Other");
        // Category deletion never affects balances (Domain 4.9.1)
        assertThat(accounts.findById(wallet.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo(balanceBefore);
    }

    @Test
    void missingCategoryReturns404() throws Exception {
        // The spec exposes no GET-by-id for categories; PUT/DELETE on a missing id -> 404
        mockMvc.perform(put("/api/categories/" + UUID.randomUUID()).contentType(JSON)
                        .content("{\"name\":\"Any\",\"color\":null}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
        mockMvc.perform(delete("/api/categories/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }
}
