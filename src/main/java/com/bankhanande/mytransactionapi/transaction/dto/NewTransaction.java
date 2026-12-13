package com.bankhanande.mytransactionapi.transaction.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** A transaction ready to be inserted, with its category already chosen. */
public record NewTransaction(
        String reference,
        int clientId,
        String source,
        BigDecimal amount,
        Instant transactionDate,
        String currencyCode,
        String transactionType,
        String description,
        String merchantReference,
        String mcc,
        int categoryId,
        Long categoryRuleId) {}
