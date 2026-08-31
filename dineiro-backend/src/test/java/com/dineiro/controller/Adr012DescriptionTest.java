package com.dineiro.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Currency;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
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
 * Review-fix regression — ADR-012 (FR03.7): the optional {@code description}
 * field on TRANSACTION is accepted, persisted and returned; updating replaces it.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:sqlite:build/review-adr012-description-test.db?foreign_keys=on")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class Adr012DescriptionTest {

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
    private UUID catId;

    @BeforeEach
    void setUp() {
        Currency brl = currencies.findByCode("BRL").orElseGet(() -> new Currency("BRL"));
        brl.setExchangeRateToBase(new BigDecimal("1.00"));
        currencies.saveAndFlush(brl);
        wallet = accounts.findByName("DescWallet").orElseGet(() -> accounts.saveAndFlush(
                new Account("DescWallet", new BigDecimal("1000.00"), brl, null))).getId();
        catId = categories.findByName("DescCat").orElseGet(() -> categories.saveAndFlush(
                new Category("DescCat", null))).getId();
    }

    @Test
    void descriptionPersistsAndRoundTrips() throws Exception {
        String body = "{\"type\":\"EXPENSE\",\"value\":\"45.90\",\"date\":\"2025-09-01\""
                + ",\"categoryId\":\"" + catId + "\",\"sourceAccountId\":\"" + wallet
                + "\",\"destinationCustom\":\"Store\",\"description\":\"August electricity bill\"}";
        String created = mockMvc.perform(post("/api/transactions").contentType(JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("August electricity bill"))
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        // Update replaces the description
        String update = "{\"type\":\"EXPENSE\",\"value\":\"45.90\",\"date\":\"2025-09-01\""
                + ",\"categoryId\":\"" + catId + "\",\"sourceAccountId\":\"" + wallet
                + "\",\"destinationCustom\":\"Store\",\"description\":\"September bill\"}";
        mockMvc.perform(put("/api/transactions/" + id).contentType(JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("September bill"));
    }

    @Test
    void descriptionIsOptional() throws Exception {
        String body = "{\"type\":\"EXPENSE\",\"value\":\"10.00\",\"date\":\"2025-09-01\""
                + ",\"categoryId\":\"" + catId + "\",\"sourceAccountId\":\"" + wallet
                + "\",\"destinationCustom\":\"Store\"}";
        mockMvc.perform(post("/api/transactions").contentType(JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").doesNotExist());
    }
}
