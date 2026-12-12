package com.bankhanande.mytransactionapi.insights.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** A client's money in and out per month, from one month to another, both inclusive. */
public record MonthlyDto(int clientId, YearMonth from, YearMonth to, String timeZone, List<CurrencyMonths> currencies) {

    /**
     * Month by month totals in one currency, oldest month first.
     * @param averageMoneyIn money in per month, over all the months asked for, to 2 decimals
     * @param averageMoneyOut money out per month, over all the months asked for, to 2 decimals
     */
    public record CurrencyMonths(
            String currency, BigDecimal averageMoneyIn, BigDecimal averageMoneyOut, List<MonthTotals> months) {}

    /** Money in and out for one month. A month without transactions has zeros. */
    public record MonthTotals(
            YearMonth month, BigDecimal moneyIn, BigDecimal moneyOut, BigDecimal net, long transactionCount) {}
}
