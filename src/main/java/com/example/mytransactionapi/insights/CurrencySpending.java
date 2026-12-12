package com.example.mytransactionapi.insights;

import java.math.BigDecimal;
import java.util.List;

/** What a client spent in one currency, split by category, biggest first. */
public record CurrencySpending(String currency, BigDecimal total, long count, List<CategorySpending> categories) {
}
