package com.example.mytransactionapi.insights;

import java.time.LocalDate;
import java.util.List;

/** A client's recurring payments, found in their transactions from one day to another. */
public record RecurringDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencyRecurring> currencies) {}
