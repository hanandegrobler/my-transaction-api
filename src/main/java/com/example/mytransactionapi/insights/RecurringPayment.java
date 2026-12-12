package com.example.mytransactionapi.insights;

import com.example.mytransactionapi.category.CategoryDto;
import java.math.BigDecimal;
import java.time.LocalDate;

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
