package com.example.mytransactionapi.insights;

import java.time.YearMonth;
import java.util.List;

/** A client's money in and out per month, from one month to another, both inclusive. */
public record MonthlyDto(
        int clientId, YearMonth from, YearMonth to, String timeZone, List<CurrencyMonths> currencies) {}
