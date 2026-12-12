package com.example.mytransactionapi.insights;

import java.math.BigDecimal;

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
