package com.example.mytransactionapi.insights;

import java.math.BigDecimal;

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
