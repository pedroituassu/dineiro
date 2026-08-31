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
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CurrencyRepository;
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
 * S3 DoD — Domain 4.1 closed semantics with the EXACT spec messages, cross-currency
 * transfer conversion + 400 refusal, filling rule, 404 semantics, DELETE.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s3-tx-api-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional // per-method rollback: MockMvc joins the test transaction (SQLite, single thread)
class TransactionApiTest {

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

    private UUID walletB;
    private UUID walletD;
    private UUID walletE;
    private UUID catId;
    private UUID xpId;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @BeforeEach
    void setUp() {
        // Idempotent across test methods: per-method rollback (@Transactional) keeps the
        // DB empty at each setUp, but find-or-create keeps this robust regardless.
        Currency brl = findOrCreateCurrency("BRL", "1.00");
        Currency usd = findOrCreateCurrency("USD", "5.20");
        Currency eur = findOrCreateCurrency("EUR", null); // rate null on purpose
        walletB = findOrCreateAccount("BRL Wallet", "1000.00", brl);
        walletD = findOrCreateAccount("USD Wallet", "0.00", usd);
        walletE = findOrCreateAccount("EUR Wallet", "0.00", eur);
        catId = findOrCreateCategory("General");
        xpId = findOrCreateCounterparty("XP Company");
    }

    private Currency findOrCreateCurrency(String code, String rate) {
        Currency c = currencies.findByCode(code).orElseGet(() -> new Currency(code));
        if (rate != null) {
            c.setExchangeRateToBase(new BigDecimal(rate));
        }
        return currencies.saveAndFlush(c);
    }

    private UUID findOrCreateAccount(String name, String initial, Currency currency) {
        return accounts.findByName(name)
                .orElseGet(() -> accounts.saveAndFlush(new Account(name, new BigDecimal(initial), currency, null)))
                .getId();
    }

    private UUID findOrCreateCategory(String name) {
        return categories.findByName(name)
                .orElseGet(() -> categories.saveAndFlush(new Category(name, null)))
                .getId();
    }

    private UUID findOrCreateCounterparty(String name) {
        return counterparties.findByName(name)
                .orElseGet(() -> counterparties.saveAndFlush(new Counterparty(name)))
                .getId();
    }

    private String txBody(String type, String value, String date, String currency,
                          String sourceId, String destId, String categoryId,
                          String counterpartyId, String sourceCustom, String destCustom) {
        return "{\"type\":\"" + type + "\",\"value\":\"" + value + "\",\"date\":\"" + date + "\""
                + (currency != null ? ",\"currency\":\"" + currency + "\"" : "")
                + (sourceId != null ? ",\"sourceAccountId\":\"" + sourceId + "\"" : "")
                + (destId != null ? ",\"destinationAccountId\":\"" + destId + "\"" : "")
                + ",\"categoryId\":\"" + categoryId + "\""
                + (counterpartyId != null ? ",\"counterpartyId\":\"" + counterpartyId + "\"" : "")
                + (sourceCustom != null ? ",\"sourceCustom\":\"" + sourceCustom + "\"" : "")
                + (destCustom != null ? ",\"destinationCustom\":\"" + destCustom + "\"" : "")
                + "}";
    }

    @Test
    void incomeRequiresInternalDestination() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("INCOME", "100.00", "2025-09-01", null, null, null, catId.toString(), null, "Acme", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("For INCOME transactions, the Destination must be an internal account."))
                .andExpect(jsonPath("$.code").value("INVALID_DESTINATION_ACCOUNT"))
                .andExpect(jsonPath("$.field").value("destinationAccountId"));
    }

    @Test
    void expenseRequiresInternalSource() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("EXPENSE", "100.00", "2025-09-01", null, null, null, catId.toString(), null, null, "Store")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("For EXPENSE transactions, the Source must be an internal account."))
                .andExpect(jsonPath("$.code").value("INVALID_SOURCE_ACCOUNT"))
                .andExpect(jsonPath("$.field").value("sourceAccountId"));
    }

    @Test
    void transferRequiresInternalDistinctAccounts() throws Exception {
        // same account on both sides
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("TRANSFER", "100.00", "2025-09-01", null, walletB.toString(), walletB.toString(), catId.toString(), null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("For TRANSFER transactions, Source and Destination must be internal and distinct accounts."))
                .andExpect(jsonPath("$.code").value("INVALID_TRANSFER_ACCOUNTS"))
                .andExpect(jsonPath("$.field").value("sourceAccountId"));
        // missing source (external)
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("TRANSFER", "100.00", "2025-09-01", null, null, walletB.toString(), catId.toString(), null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("For TRANSFER transactions, Source and Destination must be internal and distinct accounts."));
    }

    @Test
    void transferRefusedWhenRateMissing() throws Exception {
        // USD (rate 5.20) -> EUR (rate null): must be refused with 400 (Domain 4.1)
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("TRANSFER", "100.00", "2025-09-01", null, walletD.toString(), walletE.toString(), catId.toString(), null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_EXCHANGE_RATE"));
    }

    @Test
    void crossCurrencyTransferComputesAndPersistsDestinationSide() throws Exception {
        // value 100 USD (source rate 5.20) -> BRL (rate 1.00): base=520, dest=520/1=520
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("TRANSFER", "100.00", "2025-09-01", null, walletD.toString(), walletB.toString(), catId.toString(), null, null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.value").value("100.00"))
                .andExpect(jsonPath("$.currency").value("USD"))   // value expressed in source currency
                .andExpect(jsonPath("$.destinationValue").value("520"))
                .andExpect(jsonPath("$.destinationCurrency").value("BRL"))
                .andExpect(jsonPath("$.isConfirmed").value(true));

        // Balances (KPI 03): source −100, destination +520
        Account source = accounts.findById(walletD).orElseThrow();
        Account dest = accounts.findById(walletB).orElseThrow();
        assertThat(source.getBalance()).isEqualByComparingTo("-100.00");
        assertThat(dest.getBalance()).isEqualByComparingTo("1520.00");
    }

    @Test
    void fillingRulePopulatesCustomFromSavedCounterparty() throws Exception {
        // INCOME with saved counterparty as source: counterparty_id AND source_custom filled
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("INCOME", "2500.00", "2025-09-01", null, null, walletB.toString(), catId.toString(), xpId.toString(), null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceCustom").value("XP Company"))
                .andExpect(jsonPath("$.counterpartyId").value(xpId.toString()));
    }

    @Test
    void freeTextWithoutCounterpartyStaysPlain() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("EXPENSE", "45.90", "2025-09-01", null, walletB.toString(), null, catId.toString(), null, null, "Central Market")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.destinationCustom").value("Central Market"))
                .andExpect(jsonPath("$.counterpartyId").doesNotExist());
    }

    @Test
    void transferCannotReferenceCounterparty() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("TRANSFER", "10.00", "2025-09-01", null, walletB.toString(), walletD.toString(), catId.toString(), xpId.toString(), null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_COUNTERPARTY"));
    }

    @Test
    void missingAccountOrCategoryReturns404() throws Exception {
        String missing = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("EXPENSE", "10.00", "2025-09-01", null, missing, null, catId.toString(), null, null, null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("EXPENSE", "10.00", "2025-09-01", null, walletB.toString(), null, missing, null, null, null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void deleteReturns204AndRecalculates() throws Exception {
        String created = mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("EXPENSE", "200.00", "2025-09-01", null, walletB.toString(), null, catId.toString(), null, null, "Store")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(delete("/api/transactions/" + id))
                .andExpect(status().isNoContent());

        Account wallet = accounts.findById(walletB).orElseThrow();
        assertThat(wallet.getBalance()).isEqualByComparingTo("1000.00"); // back to initial
    }

    @Test
    void incomeCurrencyInheritsDestinationWallet() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(txBody("INCOME", "10.00", "2025-09-01", null, null, walletD.toString(), catId.toString(), null, "Acme", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("USD")); // inherited from destination wallet
    }
}
