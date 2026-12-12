package com.example.mytransactionapi.insights;

import java.time.LocalDate;
import java.util.List;

/**
 * Transactions no category rule matched, across all clients, grouped by merchant, most common first.
 * @param withoutDescription uncategorised transactions with no description, which no description rule could match
 */
public record UncategorisedDto(
        LocalDate from,
        LocalDate to,
        String timeZone,
        long uncategorisedCount,
        long withoutDescription,
        List<UncategorisedDescription> descriptions) {}
