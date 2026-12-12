package com.example.mytransactionapi.insights;

import com.example.mytransactionapi.category.CategoryDto;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a client spent at one merchant.
 * @param merchant the description with numbers and symbols removed, in capitals, such as UBER EATS
 * @param category the category of the latest payment
 * @param average the average payment, to 2 decimals
 */
public record MerchantSpending(
        String merchant, CategoryDto category, BigDecimal total, long count, BigDecimal average, LocalDate lastPaid) {}
