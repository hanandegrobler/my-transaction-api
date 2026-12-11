package com.example.mytransactionapi.kafka;

import java.util.Set;
import java.util.regex.Pattern;

import com.example.mytransactionapi.category.CategoryMatcher;
import com.example.mytransactionapi.category.CategoryMatcher.Match;
import com.example.mytransactionapi.category.CategoryMatcher.MatchedBy;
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

	private static final Pattern MCC_FORMAT = Pattern.compile("\\d{4}");

	private final JsonMapper jsonMapper;

	private final Validator validator;

	private final TransactionRepository repository;

	private final MeterRegistry registry;

	private final TransactionTopicProperties topics;

	private final CategoryMatcher categoryMatcher;

	private final Timer saveTimer;

	public TransactionConsumer(JsonMapper jsonMapper, Validator validator, TransactionRepository repository,
			MeterRegistry registry, TransactionTopicProperties topics, CategoryMatcher categoryMatcher) {
		this.jsonMapper = jsonMapper;
		this.validator = validator;
		this.repository = repository;
		this.registry = registry;
		this.topics = topics;
		this.categoryMatcher = categoryMatcher;
		// Start each source's counters at zero, so the first message shows up as an increase
		for (String source : topics.sources()) {
			consumed("saved", source);
			consumed("duplicate", source);
		}
		// Same for the categorised counters: how each saved transaction got its category
		for (MatchedBy matchedBy : MatchedBy.values()) {
			categorised(matchedBy);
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

		// The transaction matters more than its category: a malformed MCC is ignored, not rejected
		String mcc = validMcc(message);
		Match category = categoryMatcher.match(message.description(), mcc);
		int inserted = saveTimer.record(() -> repository.insertIfAbsent(message.reference(), message.clientId(), source,
				message.amount(), message.transactionDate(), message.currencyCode(),
				message.transactionType().name(), message.description(), message.merchantReference(), mcc,
				category.categoryId(), category.ruleId()));
		if (inserted == 1) {
			consumed("saved", source).increment();
			categorised(category.matchedBy()).increment();
		}
		else {
			consumed("duplicate", source).increment();
			log.info("Ignoring duplicate transaction {} from {}", message.reference(), source);
		}
	}

	public String[] topicNames() {
		return topics.names().toArray(String[]::new);
	}

	/** The message's MCC if it has 4 digits. Otherwise null, with a warning, and the transaction is still saved. */
	private String validMcc(TransactionMessage message) {
		String mcc = message.mcc();
		if (mcc == null) {
			return null;
		}
		if (!MCC_FORMAT.matcher(mcc).matches()) {
			log.warn("Ignoring invalid mcc \"{}\" on transaction {}: it must be 4 digits", forLog(mcc), forLog(message.reference()));
			return null;
		}
		return mcc;
	}

	/** Shortens a value from a message and replaces anything but printable ASCII, so it is safe to log. */
	private static String forLog(String value) {
		String printable = value.replaceAll("[^\\x20-\\x7E]", "?");
		return printable.length() <= 20 ? printable : printable.substring(0, 20) + "...";
	}

	private Counter categorised(MatchedBy matchedBy) {
		return registry.counter("transactions.categorised", "matched_by", matchedBy.tag());
	}

	private Counter consumed(String result, String source) {
		return registry.counter("transactions.consumed", "result", result, "reason", "none", "source", source);
	}

}
