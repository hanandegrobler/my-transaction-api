package com.bankhanande.mytransactionapi.transaction.repository;

import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Turns a {@link TransactionFilter} into a JPA query condition. */
public final class TransactionSpecifications {

    private TransactionSpecifications() {}

    public static Specification<Transaction> matching(TransactionFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            // client_id and transaction_date come first, so ix_transactions_client_date can be used
            conditions.add(cb.equal(root.get("clientId"), filter.clientId()));
            if (filter.start() != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("transactionDate"), filter.start()));
            }
            if (filter.end() != null) {
                conditions.add(cb.lessThan(root.get("transactionDate"), filter.end()));
            }
            if (filter.type() != null) {
                conditions.add(cb.equal(root.get("transactionType"), filter.type()));
            }
            if (filter.currencyCode() != null) {
                conditions.add(cb.equal(root.get("currencyCode"), filter.currencyCode()));
            }
            if (filter.source() != null) {
                conditions.add(cb.equal(root.get("source"), filter.source()));
            }
            if (filter.categoryId() != null) {
                // Comparing the id doesn't need a join to categories
                conditions.add(cb.equal(root.get("category").get("id"), filter.categoryId()));
            }
            if (filter.minAmount() != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("amount"), filter.minAmount()));
            }
            if (filter.maxAmount() != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("amount"), filter.maxAmount()));
            }
            if (filter.text() != null) {
                String pattern = "%" + escapeLike(filter.text().toUpperCase(Locale.ROOT)) + "%";
                conditions.add(cb.or(
                        cb.like(cb.upper(root.get("description")), pattern, '\\'),
                        cb.like(cb.upper(root.get("merchantReference")), pattern, '\\')));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }

    /** Makes %, _ and \ in the search text match themselves, instead of acting as LIKE wildcards. */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
