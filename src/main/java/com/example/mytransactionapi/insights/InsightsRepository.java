package com.example.mytransactionapi.insights;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.example.mytransactionapi.api.Period;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Totals and other figures worked out by the database. Each method is one SQL query that filters on client_id and
 * transaction_date first, so it uses ix_transactions_client_date and only reads that client's rows for the period.
 */
@Repository
public class InsightsRepository {

	private final JdbcClient jdbc;

	public InsightsRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<CurrencySummary> summary(int clientId, Period period) {
		return jdbc.sql("""
				SELECT currency_code,
				       coalesce(sum(amount) FILTER (WHERE transaction_type = 'CREDIT'), 0) AS money_in,
				       coalesce(sum(amount) FILTER (WHERE transaction_type = 'DEBIT'), 0)  AS money_out,
				       count(*)                                                            AS transaction_count,
				       count(*) FILTER (WHERE transaction_type = 'CREDIT')                 AS money_in_count,
				       count(*) FILTER (WHERE transaction_type = 'DEBIT')                  AS money_out_count,
				       round(avg(amount) FILTER (WHERE transaction_type = 'DEBIT'), 2)     AS average_money_out,
				       max(amount) FILTER (WHERE transaction_type = 'DEBIT')               AS largest_money_out,
				       count(*) FILTER (WHERE c.code = 'UNCATEGORISED')                    AS uncategorised_count
				FROM transactions t
				JOIN categories c ON c.id = t.category_id
				WHERE t.client_id = :clientId AND t.transaction_date >= :start AND t.transaction_date < :end
				GROUP BY currency_code
				ORDER BY currency_code
				""")
			.param("clientId", clientId)
			.param("start", utc(period.start()))
			.param("end", utc(period.end()))
			.query((rs, rowNum) -> new CurrencySummary(rs.getString("currency_code"), rs.getBigDecimal("money_in"),
					rs.getBigDecimal("money_out"), rs.getBigDecimal("money_in").subtract(rs.getBigDecimal("money_out")),
					rs.getLong("transaction_count"), rs.getLong("money_in_count"), rs.getLong("money_out_count"),
					rs.getBigDecimal("average_money_out"), rs.getBigDecimal("largest_money_out"),
					rs.getLong("uncategorised_count")))
			.list();
	}

	private static OffsetDateTime utc(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

}
