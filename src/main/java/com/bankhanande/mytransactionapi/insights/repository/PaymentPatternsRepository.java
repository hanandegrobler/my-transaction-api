package com.bankhanande.mytransactionapi.insights.repository;

import com.bankhanande.mytransactionapi.api.Period;
import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import com.bankhanande.mytransactionapi.insights.dto.UncategorisedDto.UncategorisedDescription;
import com.bankhanande.mytransactionapi.insights.dto.UnusualDto.UnusualTransaction;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Queries that look at payments by merchant: top merchants, recurring, unusual and uncategorised payments. */
@Repository
public class PaymentPatternsRepository {

    /**
     * The merchant a transaction was paid to, worked out from its description: numbers and the symbols # * / - become
     * spaces, runs of spaces become one, and the result is in capitals. "Uber Eats 1234" and "UBER EATS #5678" are both
     * UBER EATS. Null if nothing is left.
     */
    static final String MERCHANT = """
			nullif(upper(btrim(regexp_replace(regexp_replace(t.description, '[0-9#*/-]+', ' ', 'g'), '\\s+', ' ', 'g'))), '')""";

    private static final int MAX_MCCS = 5;

    private final JdbcClient jdbc;

    public PaymentPatternsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The merchants a client spent most at, per currency, the top {@code limit} in each. */
    public List<MerchantRow> topMerchants(int clientId, Period period, int limit, ZoneId zone) {
        return jdbc.sql("""
				WITH merchants AS (
				    SELECT t.currency_code, %s AS merchant,
				           sum(t.amount) AS total, count(*) AS count, max(t.transaction_date) AS last_paid,
				           (array_agg(c.code ORDER BY t.transaction_date DESC))[1] AS category_code,
				           (array_agg(c.name ORDER BY t.transaction_date DESC))[1] AS category_name
				    FROM transactions t
				    JOIN categories c ON c.id = t.category_id
				    WHERE t.client_id = :clientId AND t.transaction_date >= :start AND t.transaction_date < :end
				      AND t.transaction_type = 'DEBIT'
				    GROUP BY t.currency_code, merchant
				)
				SELECT * FROM (
				    SELECT m.*, row_number() OVER (PARTITION BY currency_code ORDER BY total DESC, merchant) AS rank
				    FROM merchants m
				    WHERE merchant IS NOT NULL
				) ranked
				WHERE rank <= :limit
				ORDER BY currency_code, rank
				""".formatted(MERCHANT))
                .param("clientId", clientId)
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .param("limit", limit)
                .query((rs, rowNum) -> new MerchantRow(
                        rs.getString("currency_code"),
                        rs.getString("merchant"),
                        new CategoryDto(rs.getString("category_code"), rs.getString("category_name")),
                        rs.getBigDecimal("total"),
                        rs.getLong("count"),
                        localDate(rs.getObject("last_paid", OffsetDateTime.class), zone)))
                .list();
    }

    /** Every DEBIT with a merchant in the period, oldest first, for finding recurring payments. */
    public List<PaymentRow> payments(int clientId, Period period, ZoneId zone) {
        return jdbc
                .sql("""
				SELECT t.currency_code, %s AS merchant, t.amount, t.transaction_date, c.code, c.name
				FROM transactions t
				JOIN categories c ON c.id = t.category_id
				WHERE t.client_id = :clientId AND t.transaction_date >= :start AND t.transaction_date < :end
				  AND t.transaction_type = 'DEBIT' AND t.description IS NOT NULL
				ORDER BY t.transaction_date, t.id
				""".formatted(MERCHANT))
                .param("clientId", clientId)
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .query((rs, rowNum) -> new PaymentRow(
                        rs.getString("currency_code"),
                        rs.getString("merchant"),
                        rs.getBigDecimal("amount"),
                        localDate(rs.getObject("transaction_date", OffsetDateTime.class), zone),
                        new CategoryDto(rs.getString("code"), rs.getString("name"))))
                .list()
                .stream()
                .filter(row -> row.merchant() != null)
                .toList();
    }

    /**
     * DEBITs in the period that are more than factor times the client's median payment in the same category and
     * currency, where the median comes from at least minHistory payments since historyStart. Uncategorised payments
     * are left out: they have nothing in common, so their median means nothing.
     */
    public List<UnusualTransaction> unusual(
            int clientId, Period period, Instant historyStart, BigDecimal factor, int minHistory, int limit) {
        return jdbc.sql("""
				WITH typical AS (
				    SELECT currency_code, category_id,
				           percentile_cont(0.5) WITHIN GROUP (ORDER BY amount)::numeric(19, 4) AS typical_amount,
				           count(*) AS based_on
				    FROM transactions
				    WHERE client_id = :clientId AND transaction_date >= :historyStart AND transaction_date < :end
				      AND transaction_type = 'DEBIT'
				      AND category_id <> (SELECT id FROM categories WHERE code = 'UNCATEGORISED')
				    GROUP BY currency_code, category_id
				    HAVING count(*) >= :minHistory
				)
				SELECT t.id, t.reference, t.transaction_date, t.description, t.amount, t.currency_code, c.code, c.name,
				       ty.typical_amount, ty.based_on, round(t.amount / ty.typical_amount, 1) AS times_typical
				FROM transactions t
				JOIN typical ty ON ty.currency_code = t.currency_code AND ty.category_id = t.category_id
				JOIN categories c ON c.id = t.category_id
				WHERE t.client_id = :clientId AND t.transaction_date >= :start AND t.transaction_date < :end
				  AND t.transaction_type = 'DEBIT' AND t.amount > ty.typical_amount * :factor
				ORDER BY t.amount / ty.typical_amount DESC, t.id
				LIMIT :limit
				""")
                .param("clientId", clientId)
                .param("historyStart", utc(historyStart))
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .param("factor", factor)
                .param("minHistory", minHistory)
                .param("limit", limit)
                .query((rs, rowNum) -> new UnusualTransaction(
                        rs.getLong("id"),
                        rs.getString("reference"),
                        rs.getObject("transaction_date", OffsetDateTime.class).toInstant(),
                        rs.getString("description"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency_code"),
                        new CategoryDto(rs.getString("code"), rs.getString("name")),
                        rs.getBigDecimal("typical_amount"),
                        rs.getBigDecimal("times_typical"),
                        rs.getLong("based_on")))
                .list();
    }

    /** How many uncategorised transactions there were in the period, across all clients, and how many had no description. */
    public UncategorisedCounts uncategorisedCounts(Period period) {
        return jdbc.sql("""
				SELECT count(*) AS total, count(*) FILTER (WHERE t.description IS NULL) AS without_description
				FROM transactions t
				WHERE t.category_id = (SELECT id FROM categories WHERE code = 'UNCATEGORISED')
				  AND t.transaction_date >= :start AND t.transaction_date < :end
				""")
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .query((rs, rowNum) -> new UncategorisedCounts(rs.getLong("total"), rs.getLong("without_description")))
                .single();
    }

    /** Uncategorised transactions in the period, across all clients, grouped by merchant, most common first. */
    public List<UncategorisedDescription> uncategorised(Period period, int limit, ZoneId zone) {
        return jdbc.sql("""
				SELECT %s AS merchant, min(t.description) AS example, count(*) AS count,
				       count(DISTINCT t.client_id) AS client_count, max(t.transaction_date) AS last_seen,
				       array_agg(DISTINCT t.mcc) FILTER (WHERE t.mcc IS NOT NULL) AS mccs
				FROM transactions t
				WHERE t.category_id = (SELECT id FROM categories WHERE code = 'UNCATEGORISED')
				  AND t.transaction_date >= :start AND t.transaction_date < :end
				  AND %s IS NOT NULL
				GROUP BY merchant
				ORDER BY count DESC, merchant
				LIMIT :limit
				""".formatted(MERCHANT, MERCHANT))
                .param("start", utc(period.start()))
                .param("end", utc(period.end()))
                .param("limit", limit)
                .query((rs, rowNum) -> new UncategorisedDescription(
                        rs.getString("merchant"),
                        rs.getString("example"),
                        rs.getLong("count"),
                        rs.getLong("client_count"),
                        mccs(rs.getArray("mccs")),
                        localDate(rs.getObject("last_seen", OffsetDateTime.class), zone)))
                .list();
    }

    public record MerchantRow(
            String currency, String merchant, CategoryDto category, BigDecimal total, long count, LocalDate lastPaid) {}

    public record PaymentRow(
            String currency, String merchant, BigDecimal amount, LocalDate date, CategoryDto category) {}

    public record UncategorisedCounts(long total, long withoutDescription) {}

    private static List<String> mccs(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray())
                .map(Object::toString)
                .sorted()
                .limit(MAX_MCCS)
                .toList();
    }

    private static LocalDate localDate(OffsetDateTime dateTime, ZoneId zone) {
        return dateTime.atZoneSameInstant(zone).toLocalDate();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
