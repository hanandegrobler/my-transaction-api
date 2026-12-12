package com.example.mytransactionapi.insights;

import com.example.mytransactionapi.category.CategoryDto;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A payment far above what the client usually pays in its category.
 * @param typicalAmount the median payment in the category and currency, over the history months
 * @param timesTypical the amount divided by the typical amount, to 1 decimal
 * @param basedOn how many payments the typical amount comes from
 */
public record UnusualTransaction(
        long id,
        String reference,
        Instant transactionDate,
        String description,
        BigDecimal amount,
        String currency,
        CategoryDto category,
        BigDecimal typicalAmount,
        BigDecimal timesTypical,
        long basedOn) {}
