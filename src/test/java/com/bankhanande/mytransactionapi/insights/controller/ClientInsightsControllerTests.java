package com.bankhanande.mytransactionapi.insights.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bankhanande.mytransactionapi.IntegrationTest;
import com.bankhanande.mytransactionapi.category.repository.CategoryRepository;
import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ClientInsightsControllerTests {

    // The tests share one database, so each test uses its own client IDs (2100xxxx in this class)

    @Autowired
    MockMvc mvc;

    @Autowired
    TransactionRepository repository;

    @Autowired
    CategoryRepository categories;

    @Test
    void summarisesEachCurrencySeparately() throws Exception {
        int client = 21000001;
        save(client, "SUM-SALARY", "30000.00", "2026-03-25T08:00:00Z", "ZAR", TransactionType.CREDIT, "INCOME");
        save(client, "SUM-GROCER", "450.25", "2026-03-02T08:00:00Z", "ZAR", TransactionType.DEBIT, "GROCERIES");
        save(client, "SUM-FUEL", "900.50", "2026-03-10T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        save(client, "SUM-ODD", "100.00", "2026-03-11T08:00:00Z", "ZAR", TransactionType.DEBIT, "UNCATEGORISED");
        save(client, "SUM-USD", "15.99", "2026-03-05T08:00:00Z", "USD", TransactionType.DEBIT, "ENTERTAINMENT");
        // 00:30 on 1 April in Johannesburg, so not in March
        save(client, "SUM-APRIL", "999.00", "2026-03-31T22:30:00Z", "ZAR", TransactionType.DEBIT, "SHOPPING");
        // Another client
        save(21000002, "SUM-OTHER", "5.00", "2026-03-05T08:00:00Z", "ZAR", TransactionType.DEBIT, "SHOPPING");

        mvc.perform(get("/api/clients/{clientId}/summary?from=2026-03-01&to=2026-03-31", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientId").value(client))
                .andExpect(jsonPath("$.from").value("2026-03-01"))
                .andExpect(jsonPath("$.to").value("2026-03-31"))
                .andExpect(jsonPath("$.timeZone").value("Africa/Johannesburg"))
                .andExpect(jsonPath("$.currencies.length()").value(2))
                // Ordered by currency code
                .andExpect(jsonPath("$.currencies[0].currency").value("USD"))
                .andExpect(jsonPath("$.currencies[0].moneyIn").value(0))
                .andExpect(jsonPath("$.currencies[0].moneyOut").value(15.99))
                .andExpect(jsonPath("$.currencies[0].net").value(-15.99))
                .andExpect(jsonPath("$.currencies[1].currency").value("ZAR"))
                .andExpect(jsonPath("$.currencies[1].moneyIn").value(30000.0))
                .andExpect(jsonPath("$.currencies[1].moneyOut").value(1450.75))
                .andExpect(jsonPath("$.currencies[1].net").value(28549.25))
                .andExpect(jsonPath("$.currencies[1].transactionCount").value(4))
                .andExpect(jsonPath("$.currencies[1].moneyInCount").value(1))
                .andExpect(jsonPath("$.currencies[1].moneyOutCount").value(3))
                .andExpect(jsonPath("$.currencies[1].averageMoneyOut").value(483.58))
                .andExpect(jsonPath("$.currencies[1].largestMoneyOut").value(900.5))
                .andExpect(jsonPath("$.currencies[1].uncategorisedCount").value(1));
    }

    @Test
    void hasNoCurrenciesWhenThereAreNoTransactionsInThePeriod() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary?from=2020-01-01&to=2020-01-31", 21000003))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currencies").isEmpty());
    }

    @Test
    void defaultsToTheCurrentMonthSoFar() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary", 21000003))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(matchesPattern("\\d{4}-\\d{2}-01")))
                .andExpect(jsonPath("$.to").value(matchesPattern("\\d{4}-\\d{2}-\\d{2}")));
    }

    @Test
    void rejectsBadRequests() throws Exception {
        mvc.perform(get("/api/clients/{clientId}/summary?from=2026-03-31&to=2026-03-01", 21000003))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'from' (2026-03-31) must not be after 'to' (2026-03-01)"));
        mvc.perform(get("/api/clients/{clientId}/summary", 1234)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/clients/{clientId}/summary?from=yesterday", 21000003))
                .andExpect(status().isBadRequest());
    }

    @Test
    void splitsSpendingByCategoryBiggestFirst() throws Exception {
        int client = 21000010;
        save(client, "CAT-GROCER-1", "300.00", "2026-03-02T08:00:00Z", "ZAR", TransactionType.DEBIT, "GROCERIES");
        save(client, "CAT-GROCER-2", "100.00", "2026-03-09T08:00:00Z", "ZAR", TransactionType.DEBIT, "GROCERIES");
        save(client, "CAT-FUEL", "600.00", "2026-03-03T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        save(client, "CAT-USD", "20.00", "2026-03-04T08:00:00Z", "USD", TransactionType.DEBIT, "ENTERTAINMENT");
        // Money in isn't spending
        save(client, "CAT-SALARY", "10000.00", "2026-03-25T08:00:00Z", "ZAR", TransactionType.CREDIT, "INCOME");
        // Outside the period
        save(client, "CAT-APRIL", "999.00", "2026-04-01T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");

        mvc.perform(get("/api/clients/{clientId}/spending-by-category?from=2026-03-01&to=2026-03-31", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-03-01"))
                .andExpect(jsonPath("$.currencies.length()").value(2))
                .andExpect(jsonPath("$.currencies[0].currency").value("USD"))
                .andExpect(jsonPath("$.currencies[0].categories[0].share").value(100.0))
                .andExpect(jsonPath("$.currencies[1].currency").value("ZAR"))
                .andExpect(jsonPath("$.currencies[1].total").value(1000.0))
                .andExpect(jsonPath("$.currencies[1].count").value(3))
                .andExpect(jsonPath("$.currencies[1].categories[*].code").value(contains("FUEL", "GROCERIES")))
                .andExpect(jsonPath("$.currencies[1].categories[0].name").value("Fuel"))
                .andExpect(jsonPath("$.currencies[1].categories[0].amount").value(600.0))
                .andExpect(jsonPath("$.currencies[1].categories[0].count").value(1))
                .andExpect(jsonPath("$.currencies[1].categories[0].share").value(60.0))
                .andExpect(jsonPath("$.currencies[1].categories[1].amount").value(400.0))
                .andExpect(jsonPath("$.currencies[1].categories[1].count").value(2))
                .andExpect(jsonPath("$.currencies[1].categories[1].share").value(40.0));
    }

    @Test
    void givesEveryMonthIncludingEmptyOnes() throws Exception {
        int client = 21000011;
        save(client, "MON-DEC", "70.00", "2025-12-15T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        save(client, "MON-JAN-IN", "1000.00", "2026-01-25T08:00:00Z", "ZAR", TransactionType.CREDIT, "INCOME");
        save(client, "MON-JAN-OUT", "200.00", "2026-01-10T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        // 00:30 on 1 March in Johannesburg, so March, not February
        save(client, "MON-MAR", "50.00", "2026-02-28T22:30:00Z", "ZAR", TransactionType.DEBIT, "FUEL");

        mvc.perform(get("/api/clients/{clientId}/monthly?months=3&to=2026-03", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-01"))
                .andExpect(jsonPath("$.to").value("2026-03"))
                .andExpect(jsonPath("$.currencies.length()").value(1))
                .andExpect(jsonPath("$.currencies[0].currency").value("ZAR"))
                .andExpect(jsonPath("$.currencies[0].averageMoneyIn").value(333.33))
                .andExpect(jsonPath("$.currencies[0].averageMoneyOut").value(83.33))
                .andExpect(jsonPath("$.currencies[0].months[*].month").value(contains("2026-01", "2026-02", "2026-03")))
                .andExpect(jsonPath("$.currencies[0].months[0].moneyIn").value(1000.0))
                .andExpect(jsonPath("$.currencies[0].months[0].moneyOut").value(200.0))
                .andExpect(jsonPath("$.currencies[0].months[0].net").value(800.0))
                .andExpect(
                        jsonPath("$.currencies[0].months[0].transactionCount").value(2))
                .andExpect(jsonPath("$.currencies[0].months[1].moneyOut").value(0))
                .andExpect(
                        jsonPath("$.currencies[0].months[1].transactionCount").value(0))
                .andExpect(jsonPath("$.currencies[0].months[2].moneyOut").value(50.0));
    }

    @Test
    void defaultsToTwelveMonthsEndingThisMonth() throws Exception {
        YearMonth now = YearMonth.now(ZoneId.of("Africa/Johannesburg"));
        mvc.perform(get("/api/clients/{clientId}/monthly", 21000003))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value(now.toString()))
                .andExpect(jsonPath("$.from").value(now.minusMonths(11).toString()))
                .andExpect(jsonPath("$.currencies").isEmpty());
    }

    @Test
    void comparesAMonthWithTheMonthBefore() throws Exception {
        int client = 21000012;
        save(client, "CMP-FEB-GROCER", "400.00", "2026-02-05T08:00:00Z", "ZAR", TransactionType.DEBIT, "GROCERIES");
        save(client, "CMP-FEB-FUEL", "500.00", "2026-02-06T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        save(client, "CMP-MAR-GROCER", "500.00", "2026-03-05T08:00:00Z", "ZAR", TransactionType.DEBIT, "GROCERIES");
        save(client, "CMP-MAR-FUEL", "500.00", "2026-03-06T08:00:00Z", "ZAR", TransactionType.DEBIT, "FUEL");
        save(client, "CMP-MAR-EAT", "150.00", "2026-03-07T08:00:00Z", "ZAR", TransactionType.DEBIT, "EATING_OUT");
        save(client, "CMP-MAR-SALARY", "9000.00", "2026-03-25T08:00:00Z", "ZAR", TransactionType.CREDIT, "INCOME");

        mvc.perform(get("/api/clients/{clientId}/spending-comparison?month=2026-03", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-03"))
                .andExpect(jsonPath("$.thisPeriod.from").value("2026-03-01"))
                .andExpect(jsonPath("$.thisPeriod.to").value("2026-03-31"))
                .andExpect(jsonPath("$.previousPeriod.from").value("2026-02-01"))
                .andExpect(jsonPath("$.previousPeriod.to").value("2026-02-28"))
                .andExpect(jsonPath("$.currencies[0].currency").value("ZAR"))
                .andExpect(jsonPath("$.currencies[0].thisPeriod").value(1150.0))
                .andExpect(jsonPath("$.currencies[0].previousPeriod").value(900.0))
                .andExpect(jsonPath("$.currencies[0].change").value(250.0))
                .andExpect(jsonPath("$.currencies[0].changePercent").value(27.8))
                // Biggest change first
                .andExpect(jsonPath("$.currencies[0].categories[*].code")
                        .value(contains("EATING_OUT", "GROCERIES", "FUEL")))
                .andExpect(
                        jsonPath("$.currencies[0].categories[0].previousPeriod").value(0))
                .andExpect(
                        jsonPath("$.currencies[0].categories[0].changePercent").value(nullValue()))
                .andExpect(jsonPath("$.currencies[0].categories[1].change").value(100.0))
                .andExpect(
                        jsonPath("$.currencies[0].categories[1].changePercent").value(25.0))
                .andExpect(jsonPath("$.currencies[0].categories[2].change").value(0.0))
                .andExpect(
                        jsonPath("$.currencies[0].categories[2].changePercent").value(0.0));
    }

    @Test
    void comparesTheCurrentMonthSoFarWithTheSameDaysOfTheMonthBefore() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        mvc.perform(get("/api/clients/{clientId}/spending-comparison", 21000003))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(YearMonth.from(today).toString()))
                .andExpect(jsonPath("$.thisPeriod.from")
                        .value(today.withDayOfMonth(1).toString()))
                .andExpect(jsonPath("$.thisPeriod.to").value(today.toString()))
                .andExpect(jsonPath("$.previousPeriod.from")
                        .value(today.minusMonths(1).withDayOfMonth(1).toString()))
                // minusMonths keeps the day, or uses the last day of a shorter month
                .andExpect(jsonPath("$.previousPeriod.to")
                        .value(today.minusMonths(1).toString()));
    }

    @Test
    void rejectsBadMonthsAndCounts() throws Exception {
        String client = "/api/clients/21000003";
        mvc.perform(get(client + "/monthly?months=0")).andExpect(status().isBadRequest());
        mvc.perform(get(client + "/monthly?months=37")).andExpect(status().isBadRequest());
        mvc.perform(get(client + "/monthly?to=2026-13"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'to' must be a month such as 2026-11"));
        mvc.perform(get(client + "/spending-comparison?month=March")).andExpect(status().isBadRequest());
        mvc.perform(get(client + "/spending-by-category?from=2026-03-31&to=2026-03-01"))
                .andExpect(status().isBadRequest());
    }

    private void save(
            int client,
            String reference,
            String amount,
            String date,
            String currency,
            TransactionType type,
            String categoryCode) {
        repository.save(new Transaction(
                reference,
                client,
                "TEST",
                new BigDecimal(amount),
                Instant.parse(date),
                currency,
                type,
                null,
                null,
                null,
                categories.findByCode(categoryCode).orElseThrow(),
                null));
    }
}
