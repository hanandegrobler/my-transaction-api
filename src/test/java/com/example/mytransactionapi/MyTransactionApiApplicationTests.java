package com.example.mytransactionapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class MyTransactionApiApplicationTests {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void contextLoads() {
		// Hibernate's ddl-auto=validate also checks that the entity matches the migrated table
	}

	@Test
	void flywayAppliesAllMigrations() {
		Integer applied = jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
		assertThat(applied).isEqualTo(3);
	}

	@Test
	void databaseRejectsInvalidRows() {
		String insert = """
				INSERT INTO transactions (reference, client_id, source, amount, transaction_date, currency_code, transaction_type)
				VALUES (?, ?, 'TEST', ?, now(), ?, ?)""";
		assertThatThrownBy(() -> jdbc.update(insert, "DB-1", 1234567, 10, "ZAR", "DEBIT"))
			.as("client_id must have 8 digits").isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insert, "DB-2", 12345678, -1, "ZAR", "DEBIT"))
			.as("amount must be positive").isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insert, "DB-3", 12345678, 10, "zar", "DEBIT"))
			.as("currency_code must be 3 capital letters").isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insert, "DB-4", 12345678, 10, "ZAR", "REFUND"))
			.as("transaction_type must be DEBIT or CREDIT").isInstanceOf(DataIntegrityViolationException.class);

		jdbc.update(insert, "DB-5", 12345678, 10, "ZAR", "DEBIT");
		assertThatThrownBy(() -> jdbc.update(insert, "DB-5", 12345678, 10, "ZAR", "DEBIT"))
			.as("reference must be unique").isInstanceOf(DataIntegrityViolationException.class);
	}

}
