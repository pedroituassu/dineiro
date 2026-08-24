package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Counterparty;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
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
 * S6 DoD — Domain 4.9.3: counterparty delete modes. Never used → direct physical;
 * used → mode required; logical → inactive (FKs + _custom kept, search works);
 * physical → referencing transactions deleted with recalc, template FK nulled,
 * _custom kept.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s6-counterparty-delete-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class CounterpartyDeleteApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CounterpartyRepository counterparties;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private RecurringTemplateRepository templates;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID wallet;
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("CpWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("CpWallet", new BigDecimal("1000.00"), brl, null))).getId();
        catId = categories.findByName("CpCat").orElseGet(() -> categories.saveAndFlush(
                new Category("CpCat", null))).getId();
    }

    private UUID createCounterparty(String name) throws Exception {
        String created = mockMvc.perform(post("/api/counterparties").contentType(JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    @Test
    void deleteNeverUsedCounterpartyIsDirectPhysical() throws Exception {
        UUID id = createCounterparty("NeverUsed");
        mockMvc.perform(delete("/api/counterparties/" + id))
                .andExpect(status().isNoContent());
        assertThat(counterparties.findById(id)).isEmpty();
    }

    @Test
    void deleteUsedCounterpartyWithoutModeIs400() throws Exception {
        UUID id = createCounterparty("UsedCp");
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"INCOME\",\"value\":\"100.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"destinationAccountId\":\"" + wallet
                                + "\",\"counterpartyId\":\"" + id + "\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/counterparties/" + id))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DELETE_MODE_REQUIRED"));
    }

    @Test
    void logicalDeleteKeepsTransactionsAndFreeTextSearch() throws Exception {
        UUID id = createCounterparty("LogicalCp");
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"INCOME\",\"value\":\"100.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"destinationAccountId\":\"" + wallet
                                + "\",\"counterpartyId\":\"" + id + "\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/counterparties/" + id).param("mode", "logical"))
                .andExpect(status().isNoContent());

        Counterparty cp = counterparties.findById(id).orElseThrow();
        assertThat(cp.isActive()).isFalse();
        // Transaction intact with FK; free-text search still finds it (filling rule)
        assertThat(transactions.count()).isEqualTo(1);
        assertThat(transactions.findAll().get(0).getCounterparty().getId()).isEqualTo(id);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/transactions?q=logicalcp"))
                .andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void physicalDeleteRemovesTransactionsRecalculatesAndNullsTemplateFk() throws Exception {
        UUID id = createCounterparty("PhysicalCp");
        // Transaction referencing it (INCOME 100 → wallet) and a template referencing it
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"INCOME\",\"value\":\"100.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"destinationAccountId\":\"" + wallet
                                + "\",\"counterpartyId\":\"" + id + "\"}"))
                .andExpect(status().isCreated());

        Counterparty cp = counterparties.findById(id).orElseThrow();
        templates.saveAndFlush(new RecurringTemplate(
                new BigDecimal("10.00"), TransactionType.EXPENSE, LocalDate.now(), null,
                RecurrenceInterval.MONTHLY, false, false, "BRL", "PhysicalCp", null,
                accounts.findById(wallet).orElseThrow(), null,
                categories.findById(catId).orElseThrow(), cp));

        mockMvc.perform(delete("/api/counterparties/" + id).param("mode", "physical"))
                .andExpect(status().isNoContent());

        assertThat(counterparties.findById(id)).isEmpty();
        assertThat(transactions.count()).isZero(); // referencing transaction deleted
        // Balance recalculated: the income (+100) is gone → back to initial 1000
        assertThat(accounts.findById(wallet).orElseThrow().getBalance())
                .isEqualByComparingTo("1000.00");
        // Template survives with counterparty_id nulled and _custom kept
        RecurringTemplate template = templates.findAll().get(0);
        assertThat(template.getCounterparty()).isNull();
        assertThat(template.getSourceCustom()).isEqualTo("PhysicalCp");
    }
}
