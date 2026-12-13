package com.bankhanande.mytransactionapi.insights.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Where a client's money went in a period: DEBIT transactions by category, one block per currency. */
public record SpendingByCategoryDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencySpending> currencies) {

    /** What a client spent in one currency, split by category, biggest first. */
    public record CurrencySpending(String currency, BigDecimal total, long count, List<CategorySpending> categories) {}

    /**
     * What a client spent in one category, in one currency.
     * @param share the percentage of the currency's total spending, to 1 decimal
     */
    public record CategorySpending(String code, String name, BigDecimal amount, long count, BigDecimal share) {}
}
