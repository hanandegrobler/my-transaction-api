package com.bankhanande.mytransactionapi.transaction.dto;

/** One transaction, and why it has its category. */
public record TransactionDetailsDto(TransactionDto transaction, CategorisationDto categorisation) {}
