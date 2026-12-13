package com.bankhanande.mytransactionapi.kafka;

import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * The JSON message expected on each transaction topic. The source comes from the topic, so a "source" field in the
 * message is ignored. The optional mcc is not validated here: the consumer ignores it if it is not 4 digits.
 */
public record TransactionMessage(
        @NotBlank @Size(max = 100) String reference,
        @NotNull @Min(10_000_000) @Max(99_999_999) Integer clientId,

        @NotNull @Positive @Digits(integer = 15, fraction = 4)
        BigDecimal amount,

        @NotNull Instant transactionDate,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currencyCode,
        @NotNull TransactionType transactionType,
        @Size(max = 255) String description,
        @Size(max = 100) String merchantReference,
        // Not validated: a bad MCC must not cost us the transaction. The consumer ignores it (see TransactionConsumer).
        String mcc) {}
