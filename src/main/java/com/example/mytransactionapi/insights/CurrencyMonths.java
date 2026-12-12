package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.util.List;

/**
 * Month by month totals in one currency, oldest month first.
 * @param averageMoneyIn money in per month, over all the months asked for, to 2 decimals
 * @param averageMoneyOut money out per month, over all the months asked for, to 2 decimals
 */
public record CurrencyMonths(
        String currency, BigDecimal averageMoneyIn, BigDecimal averageMoneyOut, List<MonthTotals> months) {}
