package com.example.mytransactionapi.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

	List<Transaction> findByClientIdOrderByTransactionDateDesc(Integer clientId);

	/** Saves the transaction unless one with the same reference exists. Returns 1 if saved, 0 if a duplicate. */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			INSERT INTO transactions (reference, client_id, source, amount, transaction_date, currency_code, transaction_type, description, merchant_reference)
			VALUES (:reference, :clientId, :source, :amount, :transactionDate, :currencyCode, :transactionType, :description, :merchantReference)
			ON CONFLICT (reference) DO NOTHING
			""")
	int insertIfAbsent(@Param("reference") String reference, @Param("clientId") Integer clientId,
			@Param("source") String source, @Param("amount") BigDecimal amount,
			@Param("transactionDate") Instant transactionDate, @Param("currencyCode") String currencyCode,
			@Param("transactionType") String transactionType, @Param("description") String description,
			@Param("merchantReference") String merchantReference);
}
