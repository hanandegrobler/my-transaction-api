package com.bankhanande.mytransactionapi.insights.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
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
        List<CurrencyComparison> currencies) {

    /** How spending in one currency changed, in total and per category, biggest change first. */
    public record CurrencyComparison(
            String currency,
            BigDecimal thisPeriod,
            BigDecimal previousPeriod,
            BigDecimal change,
            BigDecimal changePercent,
            List<CategoryChange> categories) {}

    /**
     * How spending in one category changed from the previous period.
     * @param change this period minus the previous one
     * @param changePercent the change as a percentage of the previous period, to 1 decimal, or null if nothing was spent
     * then
     */
    public record CategoryChange(
            String code,
            String name,
            BigDecimal thisPeriod,
            BigDecimal previousPeriod,
            BigDecimal change,
            BigDecimal changePercent) {}

    /** The days a figure covers, both inclusive. */
    public record DateRange(LocalDate from, LocalDate to) {}
}
