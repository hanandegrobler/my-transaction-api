package com.bankhanande.mytransactionapi.insights.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A client's totals for a period. Amounts in different currencies are never added together, so there is one block
 * per currency, and no blocks if the client has no transactions in the period.
 * @param from the first day, inclusive
 * @param to the last day, inclusive
 * @param timeZone the time zone the days are in
 */
public record ClientSummaryDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencySummary> currencies) {

    /**
     * A client's totals in one currency. Money in is CREDIT transactions, money out is DEBIT transactions.
     * @param net money in minus money out
     * @param averageMoneyOut the average DEBIT amount, or null if there were none
     * @param largestMoneyOut the largest DEBIT amount, or null if there were none
     * @param uncategorisedCount how many transactions no category rule matched
     */
    public record CurrencySummary(
            String currency,
            BigDecimal moneyIn,
            BigDecimal moneyOut,
            BigDecimal net,
            long transactionCount,
            long moneyInCount,
            long moneyOutCount,
            BigDecimal averageMoneyOut,
            BigDecimal largestMoneyOut,
            long uncategorisedCount) {}
}
