package com.example.mytransactionapi.insights;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.mytransactionapi.IntegrationTest;
import com.example.mytransactionapi.category.CategoryRepository;
import com.example.mytransactionapi.transaction.Transaction;
import com.example.mytransactionapi.transaction.TransactionRepository;
import com.example.mytransactionapi.transaction.TransactionType;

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
		mvc.perform(get("/api/clients/{clientId}/summary?from=yesterday", 21000003)).andExpect(status().isBadRequest());
	}

	private void save(int client, String reference, String amount, String date, String currency, TransactionType type,
			String categoryCode) {
		repository.save(new Transaction(reference, client, "TEST", new BigDecimal(amount), Instant.parse(date), currency,
				type, null, null, null, categories.findByCode(categoryCode).orElseThrow(), null));
	}

}
