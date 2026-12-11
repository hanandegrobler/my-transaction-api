package com.example.mytransactionapi.transaction;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/clients/{clientId}/transactions")
public class TransactionController {

	private final TransactionRepository repository;

	public TransactionController(TransactionRepository repository) {
		this.repository = repository;
	}

	@GetMapping
	public List<TransactionDto> findByClient(@PathVariable @Min(10_000_000) @Max(99_999_999) Integer clientId) {
		return repository.findByClientIdOrderByTransactionDateDesc(clientId).stream().map(TransactionDto::from).toList();
	}
}
