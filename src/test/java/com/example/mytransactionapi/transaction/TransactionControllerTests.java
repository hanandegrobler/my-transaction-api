package com.example.mytransactionapi.transaction;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.mytransactionapi.IntegrationTest;
import com.example.mytransactionapi.category.Category;
import com.example.mytransactionapi.category.CategoryRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class TransactionControllerTests {

	// Each test class uses its own client IDs, because the tests share one database
	private static final int CLIENT = 20000001;

	private static final int OTHER_CLIENT = 20000002;

	@Autowired
	MockMvc mvc;

	@Autowired
	TransactionRepository repository;

	@Autowired
	CategoryRepository categories;

	@Test
	void returnsTheClientsTransactionsNewestFirst() throws Exception {
		Category groceries = categories.findByCode("GROCERIES").orElseThrow();
		Category uncategorised = categories.findByCode("UNCATEGORISED").orElseThrow();
		repository.save(new Transaction("API-OLD", CLIENT, "TEST", new BigDecimal("10.1234"),
				Instant.parse("2026-01-01T08:00:00Z"), "ZAR", TransactionType.DEBIT, null, null, null, uncategorised, null));
		repository.save(new Transaction("API-NEW", CLIENT, "TEST", new BigDecimal("99.5000"),
				Instant.parse("2026-02-01T08:00:00Z"), "USD", TransactionType.CREDIT, "Salary", "PAYROLL-2026-02", "5411", groceries, 7L));
		repository.save(new Transaction("API-OTHER", OTHER_CLIENT, "TEST", BigDecimal.ONE,
				Instant.parse("2026-03-01T08:00:00Z"), "ZAR", TransactionType.DEBIT, null, null, null, uncategorised, null));

		mvc.perform(get("/api/clients/{clientId}/transactions", CLIENT))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].reference").value(contains("API-NEW", "API-OLD")))
			.andExpect(jsonPath("$[0].clientId").value(CLIENT))
			.andExpect(jsonPath("$[0].amount").value(99.5))
			.andExpect(jsonPath("$[0].currencyCode").value("USD"))
			.andExpect(jsonPath("$[0].transactionType").value("CREDIT"))
			.andExpect(jsonPath("$[0].description").value("Salary"))
			.andExpect(jsonPath("$[0].merchantReference").value("PAYROLL-2026-02"))
			.andExpect(jsonPath("$[0].mcc").value("5411"))
			.andExpect(jsonPath("$[0].category.code").value("GROCERIES"))
			.andExpect(jsonPath("$[0].category.name").value("Groceries"))
			.andExpect(jsonPath("$[1].mcc").value(nullValue()))
			.andExpect(jsonPath("$[1].category.code").value("UNCATEGORISED"))
			.andExpect(jsonPath("$[1].description").value(nullValue()))
			.andExpect(jsonPath("$[1].merchantReference").value(nullValue()));
	}

	@Test
	void returnsAnEmptyListForAClientWithoutTransactions() throws Exception {
		mvc.perform(get("/api/clients/{clientId}/transactions", 29999999))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").isEmpty());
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

}
