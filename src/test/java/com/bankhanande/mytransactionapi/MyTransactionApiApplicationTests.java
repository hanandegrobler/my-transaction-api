package com.bankhanande.mytransactionapi;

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
        Integer applied =
                jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertThat(applied).isEqualTo(6);
    }

    @Test
    void databaseRejectsInvalidRows() {
        String insert = """
				INSERT INTO transactions (reference, client_id, source, amount, transaction_date, currency_code, transaction_type, category_id)
				VALUES (?, ?, 'TEST', ?, now(), ?, ?, (SELECT id FROM categories WHERE code = 'UNCATEGORISED'))""";
        assertThatThrownBy(() -> jdbc.update(insert, "DB-1", 1234567, 10, "ZAR", "DEBIT"))
                .as("client_id must have 8 digits")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DB-2", 12345678, -1, "ZAR", "DEBIT"))
                .as("amount must be positive")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DB-3", 12345678, 10, "zar", "DEBIT"))
                .as("currency_code must be 3 capital letters")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DB-4", 12345678, 10, "ZAR", "REFUND"))
                .as("transaction_type must be DEBIT or CREDIT")
                .isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update(insert, "DB-5", 12345678, 10, "ZAR", "DEBIT");
        assertThatThrownBy(() -> jdbc.update(insert, "DB-5", 12345678, 10, "ZAR", "DEBIT"))
                .as("reference must be unique")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsInvalidCategoryRules() {
        String insert = "INSERT INTO category_rules (category_id, match_type, mcc_from, mcc_to, pattern) "
                + "VALUES ((SELECT id FROM categories WHERE code = 'GROCERIES'), ?, ?, ?, ?)";
        assertThatThrownBy(() -> jdbc.update(insert, "MCC", 5500, 5400, null))
                .as("an MCC range must not end before it starts")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "MCC", 5000, 10000, null))
                .as("an MCC has 4 digits")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "MCC", 5000, 5001, "SOMETHING"))
                .as("an MCC rule has no pattern")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "MCC", 5411, 5411, null))
                .as("the same MCC range can't have two rules")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DESCRIPTION_CONTAINS", null, null, "AB"))
                .as("a pattern needs at least 3 characters")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DESCRIPTION_CONTAINS", null, null, "lower case"))
                .as("a pattern must be in capitals")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DESCRIPTION_CONTAINS", 5000, 5001, "SOMETHING"))
                .as("a description rule has no MCC range")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "DESCRIPTION_STARTS_WITH", null, null, "CHECKERS"))
                .as("the same pattern can't have two rules")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "SOUNDS_LIKE", null, null, "CHECKERS"))
                .as("the match type must be known")
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
