package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.util.List;

/**
 * A client's recurring payments in one currency, biggest first.
 * @param activeMonthlyTotal what the active recurring payments add up to each month
 */
public record CurrencyRecurring(String currency, BigDecimal activeMonthlyTotal, List<RecurringPayment> payments) {
}
