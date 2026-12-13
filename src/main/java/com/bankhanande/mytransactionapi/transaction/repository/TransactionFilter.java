package com.bankhanande.mytransactionapi.transaction.repository;

import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * What to filter a client's transactions by. Every field except clientId is optional: null means "don't filter".
 * @param start the earliest transaction date (inclusive)
 * @param end the transaction date to stop before (exclusive)
 * @param text text to find in the description or merchant reference, ignoring case
 */
public record TransactionFilter(
        int clientId,
        Instant start,
        Instant end,
        TransactionType type,
        String currencyCode,
        String source,
        Integer categoryId,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String text) {}
