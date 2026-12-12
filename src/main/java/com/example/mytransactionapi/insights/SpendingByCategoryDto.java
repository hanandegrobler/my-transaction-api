package com.example.mytransactionapi.insights;

import java.time.LocalDate;
import java.util.List;

/** Where a client's money went in a period: DEBIT transactions by category, one block per currency. */
public record SpendingByCategoryDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencySpending> currencies) {}
