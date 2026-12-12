package com.example.mytransactionapi.insights;

import java.math.BigDecimal;

/**
 * What a client spent in one category, in one currency.
 * @param share the percentage of the currency's total spending, to 1 decimal
 */
public record CategorySpending(String code, String name, BigDecimal amount, long count, BigDecimal share) {
}
