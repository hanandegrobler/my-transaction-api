package com.example.mytransactionapi.insights;

import java.time.LocalDate;
import java.util.List;

/**
 * Uncategorised transactions that share a merchant, across all clients: a candidate for a new category rule.
 * @param merchant the description with numbers and symbols removed, in capitals
 * @param example one of the descriptions as it was sent
 * @param clientCount how many different clients have it
 * @param mccs the merchant category codes it came with, up to 5
 */
public record UncategorisedDescription(
        String merchant, String example, long count, long clientCount, List<String> mccs, LocalDate lastSeen) {}
