package com.example.mytransactionapi.insights;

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
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencySummary> currencies) {}
