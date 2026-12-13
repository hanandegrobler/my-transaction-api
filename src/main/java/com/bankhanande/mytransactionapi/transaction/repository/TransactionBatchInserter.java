package com.bankhanande.mytransactionapi.transaction.repository;

import com.bankhanande.mytransactionapi.transaction.dto.NewTransaction;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves many transactions with one SQL statement and one commit. That is what makes bulk loading fast: the cost of a
 * network round trip and a commit is paid once per batch instead of once per transaction.
 *
 * <p>
 * Each column is sent as one array and unpacked by the database with unnest(). Everything travels as text and is cast
 * in SQL, so no driver-specific array types are needed. A transaction whose reference already exists is skipped, so a
 * message delivered twice is saved once.
 */
@Component
public class TransactionBatchInserter {

    private static final String INSERT = """
			INSERT INTO transactions (reference, client_id, source, amount, transaction_date, currency_code,
			                          transaction_type, description, merchant_reference, mcc, category_id,
			                          category_rule_id)
			SELECT reference, client_id::integer, source, amount::numeric, transaction_date::timestamptz,
			       currency_code, transaction_type, description, merchant_reference, mcc, category_id::integer,
			       category_rule_id::bigint
			FROM unnest(?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::text[], ?::text[],
			            ?::text[], ?::text[], ?::text[], ?::text[])
			     AS t (reference, client_id, source, amount, transaction_date, currency_code, transaction_type,
			           description, merchant_reference, mcc, category_id, category_rule_id)
			ON CONFLICT (reference) DO NOTHING
			RETURNING reference
			""";

    private final JdbcTemplate jdbc;

    public TransactionBatchInserter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Saves the transactions in one commit, all or nothing.
     * @return the references that were saved. A transaction missing from it already existed.
     */
    @Transactional
    public Set<String> insertAll(List<NewTransaction> transactions) {
        if (transactions.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.query(
                connection -> {
                    PreparedStatement statement = connection.prepareStatement(INSERT);
                    int column = 1;
                    statement.setArray(column++, column(connection, transactions, NewTransaction::reference));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::clientId));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::source));
                    statement.setArray(
                            column++,
                            column(connection, transactions, t -> t.amount().toPlainString()));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::transactionDate));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::currencyCode));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::transactionType));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::description));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::merchantReference));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::mcc));
                    statement.setArray(column++, column(connection, transactions, NewTransaction::categoryId));
                    statement.setArray(column, column(connection, transactions, NewTransaction::categoryRuleId));
                    return statement;
                },
                (resultSet, rowNum) -> resultSet.getString(1)));
    }

    /** One column of the batch as a text array. A null value stays null. */
    private static Array column(
            Connection connection, List<NewTransaction> transactions, Function<NewTransaction, Object> value)
            throws SQLException {
        String[] values = new String[transactions.size()];
        for (int i = 0; i < values.length; i++) {
            Object cell = value.apply(transactions.get(i));
            values[i] = (cell == null) ? null : cell.toString();
        }
        return connection.createArrayOf("text", values);
    }
}
