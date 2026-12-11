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
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TransactionConsumer {

	private static final Logger log = LoggerFactory.getLogger(TransactionConsumer.class);

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionRepository repository;

	private final MeterRegistry registry;

	private final TransactionTopicProperties topics;

	private final Timer saveTimer;

	public TransactionConsumer(JsonMapper jsonMapper, Validator validator, TransactionRepository repository,
			MeterRegistry registry, TransactionTopicProperties topics) {
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.repository = repository;
		this.registry = registry;
		this.topics = topics;
		// Start each source's counters at zero, so the first message shows up as an increase
		for (String source : topics.sources()) {
			consumed("saved", source);
			consumed("duplicate", source);
		}
		this.saveTimer = Timer.builder("transactions.save").description("Time to save a transaction from Kafka")
			.register(registry);
	}

	/** Listens to every topic in app.kafka.topics ("__listener" is this bean). */
	@KafkaListener(topics = "#{__listener.topicNames()}")
	public void consume(String payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
		String source = topics.sourceOf(topic);
		TransactionMessage message = jsonMapper.readValue(payload, TransactionMessage.class);

		Set<ConstraintViolation<TransactionMessage>> violations = validator.validate(message);
		if (!violations.isEmpty()) {
			throw new ConstraintViolationException(violations);
		}

		int inserted = saveTimer.record(() -> repository.insertIfAbsent(message.reference(), message.clientId(), source,
				message.amount(), message.transactionDate(), message.currencyCode(),
				message.transactionType().name(), message.description(), message.merchantReference()));
		if (inserted == 1) {
			consumed("saved", source).increment();
		}
		else {
			consumed("duplicate", source).increment();
			log.info("Ignoring duplicate transaction {} from {}", message.reference(), source);
		}
	}

	public String[] topicNames() {
		return topics.names().toArray(String[]::new);
	}

	private Counter consumed(String result, String source) {
		return registry.counter("transactions.consumed", "result", result, "reason", "none", "source", source);
	}

}
