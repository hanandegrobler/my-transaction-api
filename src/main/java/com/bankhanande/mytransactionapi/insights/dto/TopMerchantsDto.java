package com.bankhanande.mytransactionapi.insights.dto;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TopMerchantsDto(
        int clientId, LocalDate from, LocalDate to, String timeZone, List<CurrencyMerchants> currencies) {

    /** The merchants a client spent most at in one currency, biggest total first. */
    public record CurrencyMerchants(String currency, List<MerchantSpending> merchants) {}

    /**
     * What a client spent at one merchant.
     * @param merchant the description with numbers and symbols removed, in capitals, such as UBER EATS
     * @param category the category of the latest payment
     * @param average the average payment, to 2 decimals
     */
    public record MerchantSpending(
            String merchant,
            CategoryDto category,
            BigDecimal total,
            long count,
            BigDecimal average,
            LocalDate lastPaid) {}
}
