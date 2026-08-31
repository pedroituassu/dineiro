package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * S6 DoD — Domain 4.9.2: account delete modes. No history → direct physical;
 * with history → mode required (4.9.5); logical hides from lists/forecast/totals
 * (includeInactive restores, balance kept); physical deletes account + its
 * transactions and recalculates the OTHER affected accounts.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s6-account-delete-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class AccountDeleteApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;
    @Autowired
    private TransactionRepository transactions;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        catId = categories.findByName("DelCat").orElseGet(() -> categories.saveAndFlush(
                new Category("DelCat", null))).getId();
    }

    private UUID createAccount(String name, String initial) throws Exception {
        String created = mockMvc.perform(post("/api/accounts").contentType(JSON)
                        .content("{\"name\":\"" + name + "\",\"initialBalance\":\"" + initial
                                + "\",\"currency\":\"BRL\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    private void expense(UUID accountId, String value, LocalDate date) throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"EXPENSE\",\"value\":\"" + value
                                + "\",\"date\":\"" + date + "\",\"categoryId\":\"" + catId
                                + "\",\"sourceAccountId\":\"" + accountId
                                + "\",\"destinationCustom\":\"Store\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void deleteWithoutHistoryIsDirectPhysical() throws Exception {
        UUID id = createAccount("NoHistory", "100.00");
        mockMvc.perform(delete("/api/accounts/" + id))
                .andExpect(status().isNoContent());
        assertThat(accounts.findById(id)).isEmpty();
    }

    @Test
    void deleteWithHistoryWithoutModeIs400() throws Exception {
        UUID id = createAccount("NeedsMode", "100.00");
        expense(id, "10.00", LocalDate.now());
        mockMvc.perform(delete("/api/accounts/" + id))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DELETE_MODE_REQUIRED"));
        mockMvc.perform(delete("/api/accounts/" + id).param("mode", "bogus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DELETE_MODE"));
    }

    @Test
    void logicalDeleteHidesFromListsForecastAndTotalsButKeepsData() throws Exception {
        UUID id = createAccount("LogicalOne", "500.00");
        expense(id, "100.00", LocalDate.now());
        assertThat(accounts.findById(id).orElseThrow().getBalance()).isEqualByComparingTo("400.00");

        mockMvc.perform(delete("/api/accounts/" + id).param("mode", "logical"))
                .andExpect(status().isNoContent());

        Account account = accounts.findById(id).orElseThrow();
        assertThat(account.isActive()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("400.00"); // balance kept

        // Hidden from the default list; includeInactive restores it
        mockMvc.perform(get("/api/accounts"))
                .andExpect(jsonPath("$.items[*].name")
                        .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("LogicalOne"))));
        mockMvc.perform(get("/api/accounts?includeInactive=true"))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.hasItem("LogicalOne")));

        // Out of the forecast total (only the inactive account exists → total 0)
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", LocalDate.now().toString())
                        .param("endDate", LocalDate.now().toString()))
                .andExpect(jsonPath("$.points[0].totalBalance").value("0"));
    }

    @Test
    void physicalDeleteRemovesAccountAndTransactionsAndRecalculatesOthers() throws Exception {
        UUID a = createAccount("PhysA", "1000.00");
        UUID b = createAccount("PhysB", "0.00");
        // Transfer A -> B (1000 - 100 = 900; B = 100), then delete A physically
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"TRANSFER\",\"value\":\"100.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"sourceAccountId\":\"" + a + "\",\"destinationAccountId\":\"" + b + "\"}"))
                .andExpect(status().isCreated());
        assertThat(accounts.findById(b).orElseThrow().getBalance()).isEqualByComparingTo("100.00");

        mockMvc.perform(delete("/api/accounts/" + a).param("mode", "physical"))
                .andExpect(status().isNoContent());

        assertThat(accounts.findById(a)).isEmpty();           // account gone
        assertThat(transactions.count()).isZero();             // its transactions gone
        assertThat(accounts.findById(b).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");                 // B recalculated from zero
    }

    @Test
    void deleteMissingAccountReturns404() throws Exception {
        mockMvc.perform(delete("/api/accounts/" + UUID.randomUUID()).param("mode", "logical"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }
}
