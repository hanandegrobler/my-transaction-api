package com.bankhanande.mytransactionapi.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankhanande.mytransactionapi.IntegrationTest;
import com.bankhanande.mytransactionapi.category.model.CategoryRule;
import com.bankhanande.mytransactionapi.category.model.MatchType;
import com.bankhanande.mytransactionapi.category.repository.CategoryRepository;
import com.bankhanande.mytransactionapi.category.repository.CategoryRuleRepository;
import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class TransactionControllerTests {

    // The tests share one database, so each test uses its own client IDs (2000xxxx in this class)

    @Autowired
    MockMvc mvc;

    @Autowired
    TransactionRepository repository;

    @Autowired
    CategoryRepository categories;

    @Autowired
    CategoryRuleRepository rules;

    @Test
    void returnsTheClientsTransactionsNewestFirst() throws Exception {
        int client = 20000001;
        save(
                client,
                "API-OLD",
                "10.1234",
                "2026-01-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                null,
                null,
                null,
                "UNCATEGORISED",
                null);
        save(
                client,
                "API-NEW",
                "99.5000",
                "2026-02-01T08:00:00Z",
                "USD",
                TransactionType.CREDIT,
                "Salary",
                "PAYROLL-2026-02",
                "5411",
                "GROCERIES",
                null);
        save(
                20000002,
                "API-OTHER",
                "1",
                "2026-03-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                null,
                null,
                null,
                "UNCATEGORISED",
                null);

        mvc.perform(get("/api/clients/{clientId}/transactions", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].reference").value(contains("API-NEW", "API-OLD")))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].clientId").value(client))
                .andExpect(jsonPath("$.items[0].amount").value(99.5))
                .andExpect(jsonPath("$.items[0].currencyCode").value("USD"))
                .andExpect(jsonPath("$.items[0].transactionType").value("CREDIT"))
                .andExpect(jsonPath("$.items[0].description").value("Salary"))
                .andExpect(jsonPath("$.items[0].merchantReference").value("PAYROLL-2026-02"))
                .andExpect(jsonPath("$.items[0].mcc").value("5411"))
                .andExpect(jsonPath("$.items[0].category.code").value("GROCERIES"))
                .andExpect(jsonPath("$.items[0].category.name").value("Groceries"))
                .andExpect(jsonPath("$.items[1].mcc").value(nullValue()))
                .andExpect(jsonPath("$.items[1].category.code").value("UNCATEGORISED"))
                .andExpect(jsonPath("$.items[1].description").value(nullValue()))
                .andExpect(jsonPath("$.items[1].merchantReference").value(nullValue()));
    }

    @Test
    void returnsAnEmptyPageForAClientWithoutTransactions() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/transactions", 29999999))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void readsFromAndToAsDaysInJohannesburg() throws Exception {
        int client = 20000010;
        // 23:30 on 28 February in Johannesburg (UTC+2)
        save(
                client,
                "TZ-FEB",
                "1",
                "2026-02-28T21:30:00Z",
                "ZAR",
                TransactionType.DEBIT,
                null,
                null,
                null,
                "UNCATEGORISED",
                null);
        // Still 28 February in UTC, but 00:30 on 1 March in Johannesburg
        save(
                client,
                "TZ-MAR",
                "1",
                "2026-02-28T22:30:00Z",
                "ZAR",
                TransactionType.DEBIT,
                null,
                null,
                null,
                "UNCATEGORISED",
                null);

        mvc.perform(get("/api/clients/{clientId}/transactions?from=2026-03-01&to=2026-03-01", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("TZ-MAR")));
        mvc.perform(get("/api/clients/{clientId}/transactions?to=2026-02-28", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("TZ-FEB")));
    }

    @Test
    void filtersByTypeCurrencySourceCategoryAmountAndText() throws Exception {
        int client = 20000011;
        save(
                client,
                "F-GROCER",
                "120.00",
                "2026-04-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "Pick n Pay Rosebank",
                "PNP-001",
                "5411",
                "GROCERIES",
                null);
        save(
                client,
                "F-FUEL",
                "800.00",
                "2026-04-02T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "Engen Sandton",
                null,
                "5541",
                "FUEL",
                null);
        save(
                client,
                "F-SALARY",
                "25000.00",
                "2026-04-25T08:00:00Z",
                "ZAR",
                TransactionType.CREDIT,
                "Salary April",
                null,
                null,
                "INCOME",
                null);
        save(
                client,
                "F-USD",
                "15.00",
                "2026-04-03T08:00:00Z",
                "USD",
                TransactionType.DEBIT,
                "Netflix",
                null,
                null,
                "ENTERTAINMENT",
                null);

        String url = "/api/clients/{clientId}/transactions";
        mvc.perform(get(url + "?type=credit", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-SALARY")));
        mvc.perform(get(url + "?currency=usd", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-USD")));
        mvc.perform(get(url + "?category=fuel", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-FUEL")));
        mvc.perform(get(url + "?minAmount=100&maxAmount=800", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-FUEL", "F-GROCER")));
        // Searches the merchant reference too, ignoring case
        mvc.perform(get(url + "?q=pnp-0", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-GROCER")));
        mvc.perform(get(url + "?q=SANDTON&type=debit&currency=ZAR&source=test", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("F-FUEL")));
        mvc.perform(get(url + "?source=POS", client))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void searchesForPercentAndUnderscoreAsPlainText() throws Exception {
        int client = 20000012;
        save(
                client,
                "LIKE-PERCENT",
                "1",
                "2026-05-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "50% off sale",
                null,
                null,
                "UNCATEGORISED",
                null);
        save(
                client,
                "LIKE-PLAIN",
                "1",
                "2026-05-02T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "500 off sale",
                null,
                null,
                "UNCATEGORISED",
                null);

        // .param, because a % in the URL template would be encoded again
        mvc.perform(get("/api/clients/{clientId}/transactions", client).param("q", "50%"))
                .andExpect(jsonPath("$.items[*].reference").value(contains("LIKE-PERCENT")));
        mvc.perform(get("/api/clients/{clientId}/transactions?q=0_", client))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void sortsByAmountAndReturnsTheRequestedPage() throws Exception {
        int client = 20000013;
        for (int amount = 1; amount <= 5; amount++) {
            save(
                    client,
                    "PAGE-" + amount,
                    String.valueOf(amount),
                    "2026-06-0" + (6 - amount) + "T08:00:00Z",
                    "ZAR",
                    TransactionType.DEBIT,
                    null,
                    null,
                    null,
                    "UNCATEGORISED",
                    null);
        }

        mvc.perform(get("/api/clients/{clientId}/transactions?sort=amount&direction=asc&size=2&page=1", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].reference").value(contains("PAGE-3", "PAGE-4")))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.totalPages").value(3));
        // The default is newest first, and PAGE-1 is the newest
        mvc.perform(get("/api/clients/{clientId}/transactions?size=2", client))
                .andExpect(jsonPath("$.items[*].reference").value(contains("PAGE-1", "PAGE-2")));
    }

    @Test
    void rejectsBadParametersAndSaysWhy() throws Exception {
        String url = "/api/clients/20000014/transactions";
        mvc.perform(get(url + "?size=201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'size' must be at most 200"));
        mvc.perform(get(url + "?type=refund"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'type' must be one of: debit, credit"));
        mvc.perform(get(url + "?category=nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Unknown category 'nope'")));
        mvc.perform(get(url + "?from=2026-02-01&to=2026-01-01")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?minAmount=10&maxAmount=5")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?sort=name")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?from=01-02-2026")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?currency=RANDS")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?minAmount=-1")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?page=-1")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?size=0")).andExpect(status().isBadRequest());
        mvc.perform(get(url + "?q=a")).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsAClientIdWithoutEightDigits() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/transactions", 1234567)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/clients/{clientId}/transactions", 123456789)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsAClientIdThatIsNotANumber() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/transactions", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void showsTheDescriptionRuleThatChoseTheCategory() throws Exception {
        CategoryRule rule = rule(MatchType.DESCRIPTION_CONTAINS);
        long id = save(
                20000020,
                "DETAIL-DESC",
                "42.50",
                "2026-07-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "Card purchase " + rule.pattern(),
                "M-1",
                null,
                codeOf(rule),
                rule.id());

        mvc.perform(get("/api/transactions/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.id").value(id))
                .andExpect(jsonPath("$.transaction.reference").value("DETAIL-DESC"))
                .andExpect(jsonPath("$.transaction.category.code").value(codeOf(rule)))
                .andExpect(jsonPath("$.categorisation.matchedBy").value("DESCRIPTION"))
                .andExpect(jsonPath("$.categorisation.rule.id").value(rule.id()))
                .andExpect(jsonPath("$.categorisation.rule.matchType").value("DESCRIPTION_CONTAINS"))
                .andExpect(jsonPath("$.categorisation.rule.pattern").value(rule.pattern()))
                .andExpect(jsonPath("$.categorisation.rule.mccFrom").value(nullValue()))
                .andExpect(jsonPath("$.categorisation.explanation")
                        .value("The description contains \"" + rule.pattern() + "\""));
    }

    @Test
    void showsTheMerchantCategoryCodeRuleThatChoseTheCategory() throws Exception {
        CategoryRule rule = rule(MatchType.MCC);
        String mcc = "%04d".formatted(rule.mccFrom());
        long id = save(
                20000021,
                "DETAIL-MCC",
                "10",
                "2026-07-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                null,
                null,
                mcc,
                codeOf(rule),
                rule.id());

        String explanation = rule.mccFrom().equals(rule.mccTo())
                ? "The merchant category code is " + mcc
                : "The merchant category code is between " + mcc + " and " + "%04d".formatted(rule.mccTo());
        mvc.perform(get("/api/transactions/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categorisation.matchedBy").value("MCC"))
                .andExpect(jsonPath("$.categorisation.rule.mccFrom").value(rule.mccFrom()))
                .andExpect(jsonPath("$.categorisation.rule.mccTo").value(rule.mccTo()))
                .andExpect(jsonPath("$.categorisation.explanation").value(explanation));
    }

    @Test
    void saysWhenNoRuleMatched() throws Exception {
        long id = save(
                20000022,
                "DETAIL-NONE",
                "10",
                "2026-07-01T08:00:00Z",
                "ZAR",
                TransactionType.DEBIT,
                "Something odd",
                null,
                null,
                "UNCATEGORISED",
                null);

        mvc.perform(get("/api/transactions/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categorisation.matchedBy").value("NONE"))
                .andExpect(jsonPath("$.categorisation.rule").value(nullValue()))
                .andExpect(jsonPath("$.categorisation.explanation")
                        .value("No category rule matched the description or the merchant category code"));
    }

    @Test
    void returnsNotFoundForAnUnknownTransaction() throws Exception {
        mvc.perform(get("/api/transactions/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No transaction with id " + Long.MAX_VALUE));
        mvc.perform(get("/api/transactions/{id}", 0)).andExpect(status().isBadRequest());
    }

    private long save(
            int client,
            String reference,
            String amount,
            String date,
            String currency,
            TransactionType type,
            String description,
            String merchantReference,
            String mcc,
            String categoryCode,
            Long ruleId) {
        return repository
                .save(new Transaction(
                        reference,
                        client,
                        "TEST",
                        new BigDecimal(amount),
                        Instant.parse(date),
                        currency,
                        type,
                        description,
                        merchantReference,
                        mcc,
                        categories.findByCode(categoryCode).orElseThrow(),
                        ruleId))
                .getId();
    }

    private CategoryRule rule(MatchType type) {
        CategoryRule rule = rules.findAll().stream()
                .filter(r -> r.matchType() == type)
                .findFirst()
                .orElseThrow();
        assertThat(rules.findById(rule.id())).contains(rule);
        return rule;
    }

    private String codeOf(CategoryRule rule) {
        return categories.findAll().stream()
                .filter(c -> c.getId() == rule.categoryId())
                .findFirst()
                .orElseThrow()
                .getCode();
    }
}
