package com.bankhanande.mytransactionapi.insights.dto;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A client's recurring payments, found in their transactions from one day to another. */
public record RecurringDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencyRecurring> currencies) {

    /**
     * A client's recurring payments in one currency, biggest first.
     * @param activeMonthlyTotal what the active recurring payments add up to each month
     */
    public record CurrencyRecurring(String currency, BigDecimal activeMonthlyTotal, List<RecurringPayment> payments) {}

    /**
     * A payment that repeats about once a month, such as a subscription or a debit order.
     * @param typicalAmount the median of the matching payments
     * @param monthsSeen how many different months it was paid in
     * @param timesPaid how many matching payments there were
     * @param nextExpected a month after the last payment
     * @param active false if it hasn't been paid for a while, so it may have been cancelled
     */
    public record RecurringPayment(
            String merchant,
            CategoryDto category,
            BigDecimal typicalAmount,
            BigDecimal lastAmount,
            int monthsSeen,
            int timesPaid,
            LocalDate firstPaid,
            LocalDate lastPaid,
            LocalDate nextExpected,
            boolean active) {}
}
