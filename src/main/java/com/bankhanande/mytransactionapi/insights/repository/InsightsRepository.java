package com.bankhanande.mytransactionapi.insights.repository;

import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.insights.dto.ClientSummaryDto.CurrencySummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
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
                .query((rs, rowNum) -> new CurrencySummary(
                        rs.getString("currency_code"),
                        rs.getBigDecimal("money_in"),
                        rs.getBigDecimal("money_out"),
                        rs.getBigDecimal("money_in").subtract(rs.getBigDecimal("money_out")),
                        rs.getLong("transaction_count"),
                        rs.getLong("money_in_count"),
                        rs.getLong("money_out_count"),
                        rs.getBigDecimal("average_money_out"),
                        rs.getBigDecimal("largest_money_out"),
                        rs.getLong("uncategorised_count")))
                .list();
    }

    /** DEBIT totals per currency and category, biggest first within each currency. */
    public List<CategoryRow> spendingByCategory(int clientId, Period period) {
        return jdbc.sql("""
				SELECT t.currency_code, c.code, c.name, sum(t.amount) AS amount, count(*) AS count
				FROM transactions t
				JOIN categories c ON c.id = t.category_id
				WHERE t.client_id = :clientId AND t.transaction_date >= :start AND t.transaction_date < :end
				  AND t.transaction_type = 'DEBIT'
				GROUP BY t.currency_code, c.code, c.name
				ORDER BY t.currency_code, amount DESC, c.code
				""")
                .param("clientId", clientId)
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .query((rs, rowNum) -> new CategoryRow(
                        rs.getString("currency_code"),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBigDecimal("amount"),
                        rs.getLong("count")))
                .list();
    }

    /**
     * Money in and out per currency and month. Months are cut in the given time zone, so a payment at 00:30 on
     * 1 March in Johannesburg counts in March. Months without transactions have no row.
     */
    public List<MonthRow> monthly(int clientId, Period period, ZoneId zone) {
        return jdbc.sql("""
				SELECT currency_code,
				       to_char(transaction_date AT TIME ZONE :zone, 'YYYY-MM')               AS month,
				       coalesce(sum(amount) FILTER (WHERE transaction_type = 'CREDIT'), 0) AS money_in,
				       coalesce(sum(amount) FILTER (WHERE transaction_type = 'DEBIT'), 0)  AS money_out,
				       count(*)                                                            AS transaction_count
				FROM transactions
				WHERE client_id = :clientId AND transaction_date >= :start AND transaction_date < :end
				GROUP BY currency_code, month
				ORDER BY currency_code, month
				""")
                .param("zone", zone.getId())
                .param("clientId", clientId)
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .query((rs, rowNum) -> new MonthRow(
                        rs.getString("currency_code"),
                        YearMonth.parse(rs.getString("month")),
                        rs.getBigDecimal("money_in"),
                        rs.getBigDecimal("money_out"),
                        rs.getLong("transaction_count")))
                .list();
    }

    /** DEBIT totals per currency and category in two periods, for every category with spending in either. */
    public List<ChangeRow> spendingInTwoPeriods(int clientId, Period current, Period previous) {
        return jdbc
                .sql("""
				SELECT t.currency_code, c.code, c.name,
				       coalesce(sum(t.amount) FILTER (WHERE t.transaction_date >= :currentStart
				                                        AND t.transaction_date < :currentEnd), 0)  AS this_period,
				       coalesce(sum(t.amount) FILTER (WHERE t.transaction_date >= :previousStart
				                                        AND t.transaction_date < :previousEnd), 0) AS previous_period
				FROM transactions t
				JOIN categories c ON c.id = t.category_id
				WHERE t.client_id = :clientId AND t.transaction_date >= :previousStart AND t.transaction_date < :currentEnd
				  AND t.transaction_type = 'DEBIT'
				GROUP BY t.currency_code, c.code, c.name
				ORDER BY t.currency_code, c.code
				""")
                .param("clientId", clientId)
                .param("currentStart", utc(current.start()))
                .param("currentEnd", utc(current.end()))
                .param("previousStart", utc(previous.start()))
                .param("previousEnd", utc(previous.end()))
                .query((rs, rowNum) -> new ChangeRow(
                        rs.getString("currency_code"),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBigDecimal("this_period"),
                        rs.getBigDecimal("previous_period")))
                // A category spent on only between the two periods (when the current month is cut short) has two zeros
                .list()
                .stream()
                .filter(row ->
                        row.thisPeriod().signum() != 0 || row.previousPeriod().signum() != 0)
                .toList();
    }

    public record CategoryRow(String currency, String code, String name, BigDecimal amount, long count) {}

    public record MonthRow(
            String currency, YearMonth month, BigDecimal moneyIn, BigDecimal moneyOut, long transactionCount) {}

    public record ChangeRow(
            String currency, String code, String name, BigDecimal thisPeriod, BigDecimal previousPeriod) {}

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
