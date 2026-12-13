package com.bankhanande.mytransactionapi.insights.repository;

import static org.hamcrest.Matchers.contains;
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
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** Top merchants, recurring payments, unusual payments and uncategorised merchants. */
@IntegrationTest
class PaymentPatternsTests {

    // The tests share one database, so each test uses its own client IDs (2200xxxx in this class)

    private static final ZoneId JOHANNESBURG = ZoneId.of("Africa/Johannesburg");

    private static int references;

    @Autowired
    MockMvc mvc;

    @Autowired
    TransactionRepository repository;

    @Autowired
    CategoryRepository categories;

    @Test
    void ranksMerchantsByTotalAndGroupsDescriptionsThatDifferOnlyInNumbers() throws Exception {
        int client = 22000001;
        save(client, "Uber Eats 1234", "100.00", "2026-05-02T08:00:00Z", "EATING_OUT", null);
        save(client, "UBER EATS #5678", "150.00", "2026-05-09T08:00:00Z", "EATING_OUT", null);
        save(client, "Checkers Sandton", "900.00", "2026-05-03T08:00:00Z", "GROCERIES", null);
        save(client, "NETFLIX.COM", "199.00", "2026-05-04T08:00:00Z", "ENTERTAINMENT", null);
        // No description, so no merchant
        save(client, null, "5000.00", "2026-05-05T08:00:00Z", "UNCATEGORISED", null);

        mvc.perform(get("/api/clients/{clientId}/top-merchants?from=2026-05-01&to=2026-05-31&limit=2", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currencies[0].currency").value("ZAR"))
                .andExpect(jsonPath("$.currencies[0].merchants[*].merchant")
                        .value(contains("CHECKERS SANDTON", "UBER EATS")))
                .andExpect(jsonPath("$.currencies[0].merchants[1].total").value(250.0))
                .andExpect(jsonPath("$.currencies[0].merchants[1].count").value(2))
                .andExpect(jsonPath("$.currencies[0].merchants[1].average").value(125.0))
                .andExpect(jsonPath("$.currencies[0].merchants[1].lastPaid").value("2026-05-09"))
                .andExpect(
                        jsonPath("$.currencies[0].merchants[1].category.code").value("EATING_OUT"));
    }

    @Test
    void findsMonthlyPaymentsButNotHabitsOrVaryingAmounts() throws Exception {
        int client = 22000002;
        LocalDate today = LocalDate.now(JOHANNESBURG);
        for (int monthsAgo = 1; monthsAgo <= 4; monthsAgo++) {
            LocalDate day = today.minusMonths(monthsAgo);
            // A subscription
            save(client, "NETFLIX.COM", "199.00", day, "ENTERTAINMENT");
            // The same coffee three times a month is a habit, not a monthly payment
            save(client, "Seattle Coffee", "35.00", day, "EATING_OUT");
            save(client, "Seattle Coffee", "35.00", day.minusDays(1), "EATING_OUT");
            save(client, "Seattle Coffee", "35.00", day.minusDays(2), "EATING_OUT");
            // Groceries every month, but never about the same amount
            save(client, "Checkers", String.valueOf(300 * monthsAgo), day, "GROCERIES");
        }
        // One Netflix payment far from the usual amount doesn't count
        save(client, "NETFLIX.COM", "399.00", today.minusMonths(5), "ENTERTAINMENT");
        // A gym contract last paid three months ago has lapsed
        for (int monthsAgo = 3; monthsAgo <= 5; monthsAgo++) {
            save(client, "Virgin Active", "550.00", today.minusMonths(monthsAgo), "HEALTH");
        }

        mvc.perform(get("/api/clients/{clientId}/recurring", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value(today.toString()))
                .andExpect(jsonPath("$.from").value(today.minusMonths(6).toString()))
                .andExpect(jsonPath("$.currencies[0].currency").value("ZAR"))
                // Only the active payments
                .andExpect(jsonPath("$.currencies[0].activeMonthlyTotal").value(199.0))
                .andExpect(jsonPath("$.currencies[0].payments[*].merchant")
                        .value(contains("VIRGIN ACTIVE", "NETFLIX.COM")))
                .andExpect(jsonPath("$.currencies[0].payments[0].active").value(false))
                .andExpect(jsonPath("$.currencies[0].payments[1].active").value(true))
                .andExpect(jsonPath("$.currencies[0].payments[1].typicalAmount").value(199.0))
                .andExpect(jsonPath("$.currencies[0].payments[1].monthsSeen").value(4))
                .andExpect(jsonPath("$.currencies[0].payments[1].timesPaid").value(4))
                .andExpect(jsonPath("$.currencies[0].payments[1].category.code").value("ENTERTAINMENT"))
                .andExpect(jsonPath("$.currencies[0].payments[1].lastPaid")
                        .value(today.minusMonths(1).toString()))
                .andExpect(jsonPath("$.currencies[0].payments[1].nextExpected")
                        .value(today.minusMonths(1).plusMonths(1).toString()));
    }

    @Test
    void flagsPaymentsFarAboveTheUsualAmountForTheCategory() throws Exception {
        int client = 22000003;
        // Six months of fuel at about R550
        save(client, "Engen", "500.00", "2026-01-10T08:00:00Z", "FUEL", null);
        save(client, "Engen", "520.00", "2026-02-10T08:00:00Z", "FUEL", null);
        save(client, "Engen", "540.00", "2026-03-10T08:00:00Z", "FUEL", null);
        save(client, "Engen", "560.00", "2026-04-10T08:00:00Z", "FUEL", null);
        save(client, "Engen", "580.00", "2026-05-10T08:00:00Z", "FUEL", null);
        save(client, "Engen", "600.00", "2026-06-02T08:00:00Z", "FUEL", null);
        save(client, "Engen", "700.00", "2026-06-10T08:00:00Z", "FUEL", null);
        long unusual = save(client, "Shell Ultra City", "2000.00", "2026-06-20T08:00:00Z", "FUEL", null);
        // Two meals out aren't enough history to know what is usual
        save(client, "Spur", "150.00", "2026-05-10T08:00:00Z", "EATING_OUT", null);
        save(client, "The Test Kitchen", "4500.00", "2026-06-15T08:00:00Z", "EATING_OUT", null);

        mvc.perform(get("/api/clients/{clientId}/unusual?from=2026-06-01&to=2026-06-30", client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.factor").value(3))
                .andExpect(jsonPath("$.historyFrom").value("2026-01-01"))
                .andExpect(jsonPath("$.transactions.length()").value(1))
                .andExpect(jsonPath("$.transactions[0].id").value(unusual))
                .andExpect(jsonPath("$.transactions[0].description").value("Shell Ultra City"))
                .andExpect(jsonPath("$.transactions[0].amount").value(2000.0))
                .andExpect(jsonPath("$.transactions[0].category.code").value("FUEL"))
                // The median of the 8 fuel payments: (560 + 580) / 2
                .andExpect(jsonPath("$.transactions[0].typicalAmount").value(570.0))
                .andExpect(jsonPath("$.transactions[0].timesTypical").value(3.5))
                .andExpect(jsonPath("$.transactions[0].basedOn").value(8));
    }

    @Test
    void listsTheMostCommonUncategorisedMerchantsAcrossClients() throws Exception {
        // May 2019 is used by no other test, because this endpoint covers all clients
        save(22000004, "MYSTERY SHOP 001", "10.00", "2019-05-02T08:00:00Z", "UNCATEGORISED", "1234");
        save(22000005, "Mystery Shop 002", "20.00", "2019-05-03T08:00:00Z", "UNCATEGORISED", "1235");
        save(22000004, "Odd thing", "30.00", "2019-05-04T08:00:00Z", "UNCATEGORISED", null);
        save(22000004, null, "40.00", "2019-05-05T08:00:00Z", "UNCATEGORISED", null);
        // Categorised, so not counted
        save(22000004, "Checkers", "50.00", "2019-05-06T08:00:00Z", "GROCERIES", null);

        mvc.perform(get("/api/insights/uncategorised?from=2019-05-01&to=2019-05-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uncategorisedCount").value(4))
                .andExpect(jsonPath("$.withoutDescription").value(1))
                .andExpect(jsonPath("$.descriptions[*].merchant").value(contains("MYSTERY SHOP", "ODD THING")))
                .andExpect(jsonPath("$.descriptions[0].count").value(2))
                .andExpect(jsonPath("$.descriptions[0].clientCount").value(2))
                .andExpect(jsonPath("$.descriptions[0].example").value("MYSTERY SHOP 001"))
                .andExpect(jsonPath("$.descriptions[0].mccs").value(contains("1234", "1235")))
                .andExpect(jsonPath("$.descriptions[0].lastSeen").value("2019-05-03"))
                .andExpect(jsonPath("$.descriptions[1].mccs").isEmpty());
        mvc.perform(get("/api/insights/uncategorised?from=2019-05-01&to=2019-05-31&limit=1"))
                .andExpect(jsonPath("$.descriptions.length()").value(1));
    }

    @Test
    void rejectsBadLimits() throws Exception {
        mvc.perform(get("/api/clients/22000009/top-merchants?limit=0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/clients/22000009/top-merchants?limit=51")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/clients/22000009/unusual?limit=201")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/clients/1/recurring")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/insights/uncategorised?limit=101")).andExpect(status().isBadRequest());
    }

    private long save(int client, String description, String amount, String date, String categoryCode, String mcc) {
        return repository
                .save(new Transaction(
                        "PATTERN-" + (++references) + "-" + client,
                        client,
                        "TEST",
                        new BigDecimal(amount),
                        Instant.parse(date),
                        "ZAR",
                        TransactionType.DEBIT,
                        description,
                        null,
                        mcc,
                        categories.findByCode(categoryCode).orElseThrow(),
                        null))
                .getId();
    }

    /** A payment at midday in Johannesburg on the given day. */
    private void save(int client, String description, String amount, LocalDate day, String categoryCode) {
        save(
                client,
                description,
                amount,
                day.atTime(LocalTime.NOON).atZone(JOHANNESBURG).toInstant().toString(),
                categoryCode,
                null);
    }
}
