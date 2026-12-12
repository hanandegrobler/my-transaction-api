package com.bankhanande.mytransactionapi.insights.dto;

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
        List<UncategorisedDescription> descriptions) {

    /**
     * Uncategorised transactions that share a merchant, across all clients: a candidate for a new category rule.
     * @param merchant the description with numbers and symbols removed, in capitals
     * @param example one of the descriptions as it was sent
     * @param clientCount how many different clients have it
     * @param mccs the merchant category codes it came with, up to 5
     */
    public record UncategorisedDescription(
            String merchant, String example, long count, long clientCount, List<String> mccs, LocalDate lastSeen) {}
}
