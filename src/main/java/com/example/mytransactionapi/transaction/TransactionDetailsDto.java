package com.example.mytransactionapi.transaction;

/** One transaction, and why it has its category. */
public record TransactionDetailsDto(TransactionDto transaction, CategorisationDto categorisation) {
}
