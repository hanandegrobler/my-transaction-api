package com.bankhanande.mytransactionapi.transaction.dto;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import com.bankhanande.mytransactionapi.transaction.model.Transaction;
import com.bankhanande.mytransactionapi.transaction.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * The transaction data the API sends to clients (a data transfer object). Kept separate from the {@link Transaction}
 * entity, so a column added to the table isn't exposed until it is added here.
 */
public record TransactionDto(
        Long id,
        String reference,
        Integer clientId,
        String source,
        BigDecimal amount,
        Instant transactionDate,
        String currencyCode,
        TransactionType transactionType,
        String description,
        String merchantReference,
        String mcc,
        CategoryDto category) {

    public static TransactionDto from(Transaction transaction) {
        return new TransactionDto(
                transaction.getId(),
                transaction.getReference(),
                transaction.getClientId(),
                transaction.getSource(),
                transaction.getAmount(),
                transaction.getTransactionDate(),
                transaction.getCurrencyCode(),
                transaction.getTransactionType(),
                transaction.getDescription(),
                transaction.getMerchantReference(),
                transaction.getMcc(),
                CategoryDto.from(transaction.getCategory()));
    }
}
