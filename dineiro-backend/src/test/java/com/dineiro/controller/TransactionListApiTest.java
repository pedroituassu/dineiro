package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Counterparty;
import com.dineiro.entity.Currency;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CurrencyRepository;
import java.math.BigDecimal;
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
 * S3 DoD — FR06: transaction history with pagination and filters
 * (dateFrom, dateTo, categoryId, accountId, counterpartyId, q) and the
 * default ordering date desc, createdAt desc (§6).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s3-list-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional // per-method rollback: MockMvc joins the test transaction (SQLite, single thread)
class TransactionListApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CounterpartyRepository counterparties;
    @Autowired
    private CurrencyRepository currencies;

    private UUID wallet;
    private UUID foodCat;
    private UUID salaryCat;
    private UUID marketCp;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @BeforeEach
    void setUp() {
        // Idempotent across test methods (DB persists within the class; tests are not @Transactional)
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("Wallet")
                .orElseGet(() -> accounts.saveAndFlush(new Account("Wallet", new BigDecimal("0.00"), brl, null)))
                .getId();
        foodCat = categories.findByName("Food")
                .orElseGet(() -> categories.saveAndFlush(new Category("Food", null))).getId();
        salaryCat = categories.findByName("Salary")
                .orElseGet(() -> categories.saveAndFlush(new Category("Salary", null))).getId();
        marketCp = counterparties.findByName("Central Market")
                .orElseGet(() -> counterparties.saveAndFlush(new Counterparty("Central Market"))).getId();
    }

    private void createTx(String type, String value, String date, String category, String counterparty,
                          String sourceCustom, String destCustom) throws Exception {
        String body = "{\"type\":\"" + type + "\",\"value\":\"" + value + "\",\"date\":\"" + date + "\""
                + (category != null ? ",\"categoryId\":\"" + category + "\"" : "")
                + (counterparty != null ? ",\"counterpartyId\":\"" + counterparty + "\"" : "")
                + (sourceCustom != null ? ",\"sourceCustom\":\"" + sourceCustom + "\"" : "")
                + (destCustom != null ? ",\"destinationCustom\":\"" + destCustom + "\"" : "")
                + (type.equals("EXPENSE") ? ",\"sourceAccountId\":\"" + wallet + "\"" : "")
                + (type.equals("INCOME") ? ",\"destinationAccountId\":\"" + wallet + "\"" : "")
                + "}";
        mockMvc.perform(post("/api/transactions").contentType(JSON).content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void defaultOrderingIsDateDescThenCreatedAtDesc() throws Exception {
        createTx("EXPENSE", "10.00", "2025-03-01", foodCat.toString(), null, null, "Old");
        createTx("EXPENSE", "20.00", "2025-03-10", foodCat.toString(), null, null, "New");
        createTx("EXPENSE", "30.00", "2025-03-05", foodCat.toString(), null, null, "Middle");

        mockMvc.perform(get("/api/transactions?size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].value").value("20.00")) // 03-10 first
                .andExpect(jsonPath("$.items[1].value").value("30.00")) // 03-05
                .andExpect(jsonPath("$.items[2].value").value("10.00")); // 03-01
    }

    @Test
    void filtersByDateRangeCategoryAccountCounterpartyAndText() throws Exception {
        createTx("EXPENSE", "45.90", "2025-03-10", foodCat.toString(), marketCp.toString(), null, null);
        createTx("INCOME", "2500.00", "2025-03-15", salaryCat.toString(), null, "XP Company", null);
        createTx("EXPENSE", "12.00", "2025-01-05", foodCat.toString(), null, null, "Corner store");

        // date range
        mockMvc.perform(get("/api/transactions?dateFrom=2025-03-01&dateTo=2025-03-31"))
                .andExpect(jsonPath("$.totalItems").value(2));
        // category
        mockMvc.perform(get("/api/transactions?categoryId=" + foodCat))
                .andExpect(jsonPath("$.totalItems").value(2));
        // account (source or destination)
        mockMvc.perform(get("/api/transactions?accountId=" + wallet))
                .andExpect(jsonPath("$.totalItems").value(3));
        // counterparty
        mockMvc.perform(get("/api/transactions?counterpartyId=" + marketCp))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].value").value("45.90"));
        // free text in source_custom/destination_custom
        mockMvc.perform(get("/api/transactions?q=company"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].value").value("2500.00"));
        // free text matches saved counterparty NAME (filling rule)
        mockMvc.perform(get("/api/transactions?q=central"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].value").value("45.90"));
        // combined: category + q
        mockMvc.perform(get("/api/transactions?categoryId=" + foodCat + "&q=corner"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].value").value("12.00"));
    }

    @Test
    void paginationEnvelopeWorks() throws Exception {
        createTx("EXPENSE", "1.00", "2025-01-01", foodCat.toString(), null, null, "One");
        createTx("EXPENSE", "2.00", "2025-01-02", foodCat.toString(), null, null, "Two");
        createTx("EXPENSE", "3.00", "2025-01-03", foodCat.toString(), null, null, "Three");

        mockMvc.perform(get("/api/transactions?page=1&size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/transactions?page=2&size=2"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void getSingleTransactionReturns404WhenMissing() throws Exception {
        mockMvc.perform(get("/api/transactions/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
    }
}
