package com.bankhanande.mytransactionapi.insights.dto;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A client's unusual payments in a period, most unusual first.
 * @param factor how many times the typical amount a payment must be over
 * @param historyFrom the first day of the payments the typical amounts come from
 */
public record UnusualDto(
        int clientId,
        LocalDate from,
        LocalDate to,
        String timeZone,
        BigDecimal factor,
        LocalDate historyFrom,
        List<UnusualTransaction> transactions) {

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
}
