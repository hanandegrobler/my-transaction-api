package com.example.mytransactionapi.kafka;

import java.util.Set;

import com.example.mytransactionapi.transaction.TransactionRepository;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TransactionConsumer {

	private static final Logger log = LoggerFactory.getLogger(TransactionConsumer.class);

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionRepository repository;

	private final Counter saved;

	private final Counter duplicates;

	private final Timer saveTimer;

	public TransactionConsumer(JsonMapper jsonMapper, Validator validator, TransactionRepository repository,
			MeterRegistry registry) {
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.repository = repository;
		this.saved = registry.counter("transactions.consumed", "result", "saved", "reason", "none");
		this.duplicates = registry.counter("transactions.consumed", "result", "duplicate", "reason", "none");
		this.saveTimer = Timer.builder("transactions.save").description("Time to save a transaction from Kafka")
			.register(registry);
	}

	@KafkaListener(topics = "${app.kafka.topic}")
	public void consume(String payload) {
		TransactionMessage message = jsonMapper.readValue(payload, TransactionMessage.class);

		Set<ConstraintViolation<TransactionMessage>> violations = validator.validate(message);
		if (!violations.isEmpty()) {
			throw new ConstraintViolationException(violations);
		}

		int inserted = saveTimer.record(() -> repository.insertIfAbsent(message.reference(), message.clientId(), message.source(),
				message.amount(), message.transactionDate(), message.currencyCode(),
				message.transactionType().name()));
		if (inserted == 1) {
			saved.increment();
		}
		else {
			duplicates.increment();
			log.info("Ignoring duplicate transaction {}", message.reference());
		}
	}
}
