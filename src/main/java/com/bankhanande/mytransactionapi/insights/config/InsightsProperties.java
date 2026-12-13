package com.bankhanande.mytransactionapi.insights.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** The thresholds that decide which payments count as recurring or unusual, from app.insights.*. */
@Validated
@ConfigurationProperties("app.insights")
public record InsightsProperties(
        @Valid @NotNull @DefaultValue Recurring recurring,
        @Valid @NotNull @DefaultValue Unusual unusual) {

    /**
     * @param lookbackMonths how far back to look for repeated payments
     * @param minMonths the fewest different months a payment must appear in
     * @param amountTolerance how far a payment may be from the typical amount, as a fraction (0.1 is 10%)
     * @param lapsedAfterDays a recurring payment not seen for this many days is no longer active
     */
    public record Recurring(
            @Min(2) @Max(36) @DefaultValue("6") int lookbackMonths,
            @Min(2) @Max(36) @DefaultValue("3") int minMonths,

            @NotNull @DecimalMin("0") @DecimalMax("1") @DefaultValue("0.10")
            BigDecimal amountTolerance,

            @Min(1) @DefaultValue("40") int lapsedAfterDays) {}

    /**
     * @param factor a payment is unusual when it is more than this many times the typical amount
     * @param historyMonths how many months of payments decide the typical amount
     * @param minHistory the fewest payments in a category needed to know its typical amount
     */
    public record Unusual(
            @NotNull @DecimalMin("1") @DefaultValue("3") BigDecimal factor,
            @Min(1) @Max(36) @DefaultValue("6") int historyMonths,
            @Min(2) @DefaultValue("5") int minHistory) {}
}
