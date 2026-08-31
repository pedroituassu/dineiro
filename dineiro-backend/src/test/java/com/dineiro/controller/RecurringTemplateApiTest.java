package com.dineiro.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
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
 * S5 DoD — FR05: template CRUD with transaction-like validations (ADR-004);
 * on-demand confirmation (Domain 4.7 rule 3) creates real confirmed
 * transactions with balance recalculation; skipped occurrences never confirm.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s5-template-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class RecurringTemplateApiTest {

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

    private UUID wallet;
    private UUID wallet2;
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("Wallet")
                .orElseGet(() -> accounts.saveAndFlush(new Account("Wallet", new BigDecimal("1000.00"), brl, null)))
                .getId();
        wallet2 = accounts.findByName("Wallet2")
                .orElseGet(() -> accounts.saveAndFlush(new Account("Wallet2", new BigDecimal("0.00"), brl, null)))
                .getId();
        catId = categories.findByName("General")
                .orElseGet(() -> categories.saveAndFlush(new Category("General", null))).getId();
    }

    private String body(String type, String value, String start, String end, String interval,
                        Boolean autoConfirm, Boolean lastDay, String source, String dest) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"type\":\"").append(type).append("\",\"value\":\"").append(value)
                .append("\",\"startDate\":\"").append(start).append("\"");
        if (end != null) {
            sb.append(",\"endDate\":\"").append(end).append("\"");
        }
        sb.append(",\"interval\":\"").append(interval).append("\"");
        if (autoConfirm != null) {
            sb.append(",\"autoConfirm\":").append(autoConfirm);
        }
        if (lastDay != null) {
            sb.append(",\"lastDayOfMonth\":").append(lastDay);
        }
        if (source != null) {
            sb.append(",\"sourceAccountId\":\"").append(source).append("\"");
        }
        if (dest != null) {
            sb.append(",\"destinationAccountId\":\"").append(dest).append("\"");
        }
        // Completeness rule (Domain 4.1): the non-wallet side of an EXPENSE template
        // must be filled — free text here (counterparty or wallet would also work).
        if (type.equals("EXPENSE") && dest == null) {
            sb.append(",\"destinationCustom\":\"Store\"");
        }
        sb.append(",\"categoryId\":\"").append(catId).append("\"}");
        return sb.toString();
    }

    @Test
    void createListAndUpdateTemplate() throws Exception {
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "800.00", "2025-01-01", "2026-12-31", "MONTHLY", true, false,
                                wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.value").value("800.00"))
                .andExpect(jsonPath("$.interval").value("MONTHLY"))
                .andExpect(jsonPath("$.autoConfirm").value(true));

        mockMvc.perform(get("/api/recurring-templates"))
                .andExpect(jsonPath("$.length()").value(1));

        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", "2025-01-01", null, "DAILY", false, false,
                                wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(put("/api/recurring-templates/" + id).contentType(JSON)
                        .content(body("EXPENSE", "20.00", "2025-01-01", null, "DAILY", true, false,
                                wallet.toString(), null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.value").value("20.00"))
                .andExpect(jsonPath("$.autoConfirm").value(true));
    }

    @Test
    void templateUsesTransactionClosedSemantics() throws Exception {
        // INCOME without internal destination
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("INCOME", "100.00", "2025-01-01", null, "MONTHLY", null, null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("For INCOME transactions, the Destination must be an internal account."))
                .andExpect(jsonPath("$.field").value("destinationAccountId"));
        // TRANSFER with same account
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("TRANSFER", "100.00", "2025-01-01", null, "MONTHLY", null, null,
                                wallet.toString(), wallet.toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSFER_ACCOUNTS"));
    }

    @Test
    void templateDateAndIntervalValidations() throws Exception {
        // endDate before startDate
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", "2025-03-01", "2025-01-01", "DAILY", null, null,
                                wallet.toString(), null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
        // lastDayOfMonth on non-MONTHLY
        mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", "2025-01-01", null, "WEEKLY", null, true,
                                wallet.toString(), null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INTERVAL"));
    }

    @Test
    void confirmSpecificOccurrenceCreatesConfirmedTransaction() throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "100.00", "2025-01-01", null, "MONTHLY", false, false,
                                wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String templateId = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"2025-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed").value(1));

        Transaction tx = transactions.findAll().get(0);
        assertThat(tx.getDate()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(tx.isConfirmed()).isTrue();
        assertThat(tx.getValue()).isEqualByComparingTo("100.00");
        assertThat(tx.getTemplate().getId().toString()).isEqualTo(templateId); // ADR-011
        // Balance recalculated: 1000 - 100 = 900
        assertThat(accounts.findById(wallet).orElseThrow().getBalance()).isEqualByComparingTo("900.00");

        // Confirming again is idempotent (no duplicate)
        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"2025-01-01\"}"))
                .andExpect(jsonPath("$.confirmed").value(0));
        assertThat(transactions.count()).isEqualTo(1);
    }

    @Test
    void confirmAllDueWithoutBody() throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", LocalDate.now().minusDays(4).toString(), null,
                                "DAILY", false, false, wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String templateId = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        // 5 due occurrences (today-4 .. today)
        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed").value(5));
        assertThat(transactions.count()).isEqualTo(5);
        assertThat(accounts.findById(wallet).orElseThrow().getBalance())
                .isEqualByComparingTo("950.00"); // 1000 - 5×10
    }

    @Test
    void skippedOccurrenceCanNeverBeConfirmed() throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", "2025-01-01", null, "MONTHLY", false, false,
                                wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String templateId = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        RecurringTemplate template = templates.findById(UUID.fromString(templateId)).orElseThrow();
        skipped.saveAndFlush(new SkippedOccurrence(template, LocalDate.of(2025, 1, 1)));

        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"2025-01-01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_SKIPPED"));
    }

    @Test
    void invalidOccurrenceDateReturns400() throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content(body("EXPENSE", "10.00", "2025-01-01", null, "MONTHLY", false, false,
                                wallet.toString(), null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String templateId = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"2025-06-15\"}")) // not a monthly occurrence (day 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OCCURRENCE_DATE"));
    }
}
