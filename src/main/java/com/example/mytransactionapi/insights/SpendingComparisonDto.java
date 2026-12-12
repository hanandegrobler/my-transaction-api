package com.example.mytransactionapi.insights;

import java.time.YearMonth;
import java.util.List;

/**
 * A month's spending (DEBIT transactions) compared with the month before.
 * @param thisPeriod the days counted in the month. For the current month, the 1st to today
 * @param previousPeriod the days counted in the month before: the same days of the month, so a month so far is
 * compared with the same part of the previous month
 */
public record SpendingComparisonDto(
        int clientId,
        YearMonth month,
        String timeZone,
        DateRange thisPeriod,
        DateRange previousPeriod,
        List<CurrencyComparison> currencies) {}
