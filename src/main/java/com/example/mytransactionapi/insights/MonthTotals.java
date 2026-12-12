package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Money in and out for one month. A month without transactions has zeros. */
public record MonthTotals(
        YearMonth month, BigDecimal moneyIn, BigDecimal moneyOut, BigDecimal net, long transactionCount) {}
