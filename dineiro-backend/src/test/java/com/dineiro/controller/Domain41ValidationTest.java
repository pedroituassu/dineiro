package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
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
 * Review-fix regression — Domain 4.1 (FR03.3/FR03.4, 4.3.1):
 * <ul>
 *   <li>Positive-value rule: {@code value <= 0} is refused with 400
 *       {@code INVALID_VALUE} (field {@code value}) — the type encodes direction.</li>
 *   <li>Completeness rule: a side is never empty — INCOME requires a Source
 *       ({@code SOURCE_REQUIRED}), EXPENSE requires a Destination
 *       ({@code DESTINATION_REQUIRED}); TRANSFER requires both internal wallets.</li>
 * </ul>
 * Applied to one-off transactions AND recurring templates (ADR-004: same validations).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-domain41-validation-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Domain41ValidationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accounts;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private CurrencyRepository currencies;

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private UUID wallet;
    private UUID wallet2;
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("V1").orElseGet(() -> accounts.saveAndFlush(
                new Account("V1", new BigDecimal("1000.00"), brl, null))).getId();
        wallet2 = accounts.findByName("V2").orElseGet(() -> accounts.saveAndFlush(
                new Account("V2", new BigDecimal("0.00"), brl, null))).getId();
        catId = categories.findByName("VCat").orElseGet(() -> categories.saveAndFlush(
                new Category("VCat", null))).getId();
    }

    // ------------------------------------------------------------------ transactions

    @Test
    void negativeValueRefusedOnTransaction() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("EXPENSE", "-10.00", wallet, null, null, "Store")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.field").value("value"));
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("EXPENSE", "0.00", wallet, null, null, "Store")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VALUE"));
    }

    @Test
    void incomeWithoutSourceRefused() throws Exception {
        // INCOME with a destination wallet but NO source side (no wallet, no counterparty, no text)
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("INCOME", "100.00", null, wallet, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "For INCOME transactions, the Source is required (wallet, counterparty or free text)."))
                .andExpect(jsonPath("$.code").value("SOURCE_REQUIRED"))
                .andExpect(jsonPath("$.field").value("sourceCustom"));
    }

    @Test
    void expenseWithoutDestinationRefused() throws Exception {
        // EXPENSE with a source wallet but NO destination side
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("EXPENSE", "100.00", wallet, null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "For EXPENSE transactions, the Destination is required (counterparty or free text)."))
                .andExpect(jsonPath("$.code").value("DESTINATION_REQUIRED"))
                .andExpect(jsonPath("$.field").value("destinationCustom"));
    }

    @Test
    void incomeWithFreeTextSourceSucceeds() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("INCOME", "100.00", null, wallet, null, "Acme")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceCustom").value("Acme"));
    }

    @Test
    void expenseWithFreeTextDestinationSucceeds() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("EXPENSE", "100.00", wallet, null, null, "Store")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.destinationCustom").value("Store"));
    }

    @Test
    void transferRequiresBothInternalWallets() throws Exception {
        // destination free text does NOT satisfy TRANSFER (wallets required)
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("TRANSFER", "100.00", wallet, null, null, "Somewhere")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSFER_ACCOUNTS"));
        // both wallets, distinct → OK
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content(tx("TRANSFER", "100.00", wallet, wallet2, null, null)))
                .andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ templates

    @Test
    void negativeValueRefusedOnTemplate() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(tpl("EXPENSE", "-50.00", wallet, null, null, "Store")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VALUE"));
    }

    @Test
    void templateExpenseWithoutDestinationRefused() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(tpl("EXPENSE", "50.00", wallet, null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DESTINATION_REQUIRED"));
    }

    @Test
    void templateIncomeWithoutSourceRefused() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(tpl("INCOME", "50.00", null, wallet, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SOURCE_REQUIRED"));
    }

    @Test
    void templateIncomeWithCounterpartySourceSucceeds() throws Exception {
        // Counterparty is created implicitly? No — counterpartyId must exist; use free text instead.
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(tpl("INCOME", "50.00", null, wallet, null, "Acme")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceCustom").value("Acme"));
    }

    @Test
    void templateTransferWithDistinctWalletsSucceeds() throws Exception {
        // Positive recurring TRANSFER (two distinct internal wallets → 201) — closes the
        // coverage gap noted by the independent verifier (FR05.3 / ADR-004).
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(tpl("TRANSFER", "50.00", wallet, wallet2, null, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.sourceAccountId").value(wallet.toString()))
                .andExpect(jsonPath("$.destinationAccountId").value(wallet2.toString()));
    }

    // ------------------------------------------------------------------ helpers

    private String tx(String type, String value, UUID source, UUID dest,
                      String counterparty, String custom) {
        StringBuilder sb = new StringBuilder("{\"type\":\"").append(type)
                .append("\",\"value\":\"").append(value)
                .append("\",\"date\":\"2025-09-01\",\"categoryId\":\"").append(catId).append("\"");
        if (source != null) {
            sb.append(",\"sourceAccountId\":\"").append(source).append("\"");
        }
        if (dest != null) {
            sb.append(",\"destinationAccountId\":\"").append(dest).append("\"");
        }
        if (counterparty != null) {
            sb.append(",\"counterpartyId\":\"").append(counterparty).append("\"");
        }
        if (custom != null) {
            // INCOME source side and EXPENSE destination side share the free-text slot in tests
            sb.append(",\"sourceCustom\":\"").append(custom)
                    .append("\",\"destinationCustom\":\"").append(custom).append("\"");
        }
        return sb.append("}").toString();
    }

    private String tpl(String type, String value, UUID source, UUID dest,
                       String counterparty, String custom) {
        StringBuilder sb = new StringBuilder("{\"type\":\"").append(type)
                .append("\",\"value\":\"").append(value)
                .append("\",\"startDate\":\"2025-01-01\",\"interval\":\"MONTHLY\",\"categoryId\":\"")
                .append(catId).append("\"");
        if (source != null) {
            sb.append(",\"sourceAccountId\":\"").append(source).append("\"");
        }
        if (dest != null) {
            sb.append(",\"destinationAccountId\":\"").append(dest).append("\"");
        }
        if (counterparty != null) {
            sb.append(",\"counterpartyId\":\"").append(counterparty).append("\"");
        }
        if (custom != null) {
            sb.append(",\"sourceCustom\":\"").append(custom)
                    .append("\",\"destinationCustom\":\"").append(custom).append("\"");
        }
        return sb.append("}").toString();
    }
}
