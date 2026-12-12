package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A client's unusual payments in a period, most unusual first.
 * @param factor how many times the typical amount a payment must be over
 * @param historyFrom the first day of the payments the typical amounts come from
 */
public record UnusualDto(
        int clientId,
        LocalDate from,
        LocalDate to,
        String timeZone,
        BigDecimal factor,
        LocalDate historyFrom,
        List<UnusualTransaction> transactions) {}
