package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.util.List;

/** How spending in one currency changed, in total and per category, biggest change first. */
public record CurrencyComparison(
        String currency,
        BigDecimal thisPeriod,
        BigDecimal previousPeriod,
        BigDecimal change,
        BigDecimal changePercent,
        List<CategoryChange> categories) {}
