package com.example.mytransactionapi.transaction;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

	// Fetch the category in the same query, so listing a client's transactions doesn't query once per row
	@EntityGraph(attributePaths = "category")
	List<Transaction> findByClientIdOrderByTransactionDateDesc(Integer clientId);

	// New transactions from Kafka are saved by TransactionBatchInserter

}
