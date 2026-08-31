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
 * S6 DoD — Domain 4.9.4: template deletion scopes. occurrence → delete/discard +
 * SKIPPED_OCCURRENCE (never regenerated/confirmed, catch-up interaction);
 * series-from → series terminated (end_date = day before); all → template +
 * generated transactions deleted with recalc. Always physical, never silent.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/s6-template-delete-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class TemplateDeleteApiTest {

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
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("TplWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("TplWallet", new BigDecimal("1000.00"), brl, null))).getId();
        catId = categories.findByName("TplCat").orElseGet(() -> categories.saveAndFlush(
                new Category("TplCat", null))).getId();
    }

    private UUID createDailyTemplate(LocalDate start) throws Exception {
        String created = mockMvc.perform(post("/api/recurring-templates").contentType(JSON)
                        .content("{\"type\":\"EXPENSE\",\"value\":\"10.00\",\"startDate\":\""
                                + start + "\",\"interval\":\"DAILY\",\"categoryId\":\"" + catId
                                + "\",\"sourceAccountId\":\"" + wallet
                                + "\",\"destinationCustom\":\"Store\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    private void confirmOccurrence(UUID templateId, LocalDate date) throws Exception {
        mockMvc.perform(post("/api/recurring-templates/" + templateId + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"" + date + "\"}"))
                .andExpect(jsonPath("$.confirmed").value(1));
    }

    @Test
    void deleteWithoutScopeIs400() throws Exception {
        UUID id = createDailyTemplate(LocalDate.now());
        mockMvc.perform(delete("/api/recurring-templates/" + id))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DELETE_SCOPE_REQUIRED"));
        mockMvc.perform(delete("/api/recurring-templates/" + id).param("scope", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DELETE_SCOPE"));
    }

    @Test
    void deleteOccurrenceConfirmedDeletesTransactionAndSkipsForever() throws Exception {
        UUID id = createDailyTemplate(LocalDate.now().minusDays(2));
        confirmOccurrence(id, LocalDate.now().minusDays(2));
        assertThat(transactions.count()).isEqualTo(1);
        assertThat(accounts.findById(wallet).orElseThrow().getBalance())
                .isEqualByComparingTo("990.00");

        mockMvc.perform(delete("/api/recurring-templates/" + id)
                        .param("scope", "occurrence")
                        .param("date", LocalDate.now().minusDays(2).toString()))
                .andExpect(status().isNoContent());

        assertThat(transactions.count()).isZero(); // confirmed tx deleted
        assertThat(accounts.findById(wallet).orElseThrow().getBalance())
                .isEqualByComparingTo("1000.00"); // recalculated
        assertThat(skipped.existsByTemplateIdAndOccurrenceDate(id, LocalDate.now().minusDays(2))).isTrue();

        // Never regenerated nor confirmed — not even by the catch-up or on-demand confirm
        mockMvc.perform(post("/api/recurring-templates/" + id + "/confirm")
                        .contentType(JSON)
                        .content("{\"occurrenceDate\":\"" + LocalDate.now().minusDays(2) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_SKIPPED"));
        assertThat(transactions.count()).isZero();
    }

    @Test
    void deleteOccurrenceUnconfirmedRecordsSkipAndRemovesFromForecast() throws Exception {
        LocalDate future = LocalDate.now().plusDays(5);
        UUID id = createDailyTemplate(future);

        mockMvc.perform(delete("/api/recurring-templates/" + id)
                        .param("scope", "occurrence")
                        .param("date", future.toString()))
                .andExpect(status().isNoContent());
        assertThat(skipped.existsByTemplateIdAndOccurrenceDate(id, future)).isTrue();

        // The skipped date is gone from the projection (base total without the impact)
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", future.toString())
                        .param("endDate", future.toString()))
                .andExpect(jsonPath("$.points[0].totalBalance").value("1000"));
    }

    @Test
    void deleteSeriesFromTerminatesTheSeries() throws Exception {
        LocalDate start = LocalDate.now().minusDays(3);
        UUID id = createDailyTemplate(start);
        confirmOccurrence(id, start); // one confirmed occurrence
        assertThat(transactions.count()).isEqualTo(1);

        LocalDate cut = LocalDate.now().plusDays(2);
        mockMvc.perform(delete("/api/recurring-templates/" + id)
                        .param("scope", "series-from")
                        .param("date", cut.toString()))
                .andExpect(status().isNoContent());

        // Series terminated: end_date = day before the cut
        RecurringTemplate template = templates.findById(id).orElseThrow();
        assertThat(template.getEndDate()).isEqualTo(cut.minusDays(1));
        // Confirmed occurrences on/after the cut are deleted (start is before cut → kept)
        assertThat(transactions.count()).isEqualTo(1);

        // No occurrences generated on/after the cut: the balance is the cache (990:
        // 1000 minus the ONE confirmed occurrence at start, which is in the cache)
        mockMvc.perform(get("/api/forecast")
                        .param("startDate", cut.toString())
                        .param("endDate", cut.plusDays(3).toString()))
                .andExpect(jsonPath("$.points[0].totalBalance").value("990"))
                .andExpect(jsonPath("$.points[3].totalBalance").value("990"));
    }

    @Test
    void deleteWholeSeriesRemovesTemplateAndGeneratedTransactions() throws Exception {
        UUID id = createDailyTemplate(LocalDate.now().minusDays(1));
        confirmOccurrence(id, LocalDate.now().minusDays(1));
        confirmOccurrence(id, LocalDate.now());
        // a manual transaction NOT generated by the template
        mockMvc.perform(post("/api/transactions").contentType(JSON)
                        .content("{\"type\":\"EXPENSE\",\"value\":\"5.00\",\"date\":\""
                                + LocalDate.now() + "\",\"categoryId\":\"" + catId
                                + "\",\"sourceAccountId\":\"" + wallet
                                + "\",\"destinationCustom\":\"Manual\"}"))
                .andExpect(status().isCreated());
        assertThat(transactions.count()).isEqualTo(3);

        mockMvc.perform(delete("/api/recurring-templates/" + id).param("scope", "all"))
                .andExpect(status().isNoContent());

        assertThat(templates.findById(id)).isEmpty();
        assertThat(transactions.count()).isEqualTo(1); // only the manual tx survives
        assertThat(accounts.findById(wallet).orElseThrow().getBalance())
                .isEqualByComparingTo("995.00"); // recalculated: 1000 - 5 (manual only)
    }

    @Test
    void deleteMissingTemplateReturns404() throws Exception {
        mockMvc.perform(delete("/api/recurring-templates/" + UUID.randomUUID()).param("scope", "all"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEMPLATE_NOT_FOUND"));
    }
}
