package com.example.mytransactionapi.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.example.mytransactionapi.IntegrationTest;

import io.micrometer.core.instrument.MeterRegistry;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

@IntegrationTest
class TransactionConsumerTests {

	private static final Duration TIMEOUT = Duration.ofSeconds(30);

	@Autowired
	KafkaTemplate<String, String> kafka;

	@Autowired
	ConsumerFactory<String, String> consumerFactory;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MeterRegistry registry;

	@ParameterizedTest
	@CsvSource({ "pos-transactions, POS", "eft-transactions, EFT",
			"debit-order-transactions, DEBIT_ORDER" })
	void savesAValidMessageWithTheTopicsSource(String topic, String expectedSource) throws Exception {
		String reference = uniqueReference();
		double savedBefore = consumed("saved", "none", expectedSource);

		send(topic, message(reference, 30000001, "Checkers Sandton", "INV-2026-0042"));

		await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
		var row = jdbc.queryForMap("SELECT * FROM transactions WHERE reference = ?", reference);
		assertThat(row.get("client_id")).isEqualTo(30000001);
		// The message says "source":"SOMETHING-ELSE", but the topic decides
		assertThat(row.get("source")).isEqualTo(expectedSource);
		assertThat(row.get("amount").toString()).isEqualTo("150.2500");
		assertThat(row.get("currency_code")).isEqualTo("ZAR");
		assertThat(row.get("transaction_type")).isEqualTo("CREDIT");
		assertThat(row.get("description")).isEqualTo("Checkers Sandton");
		assertThat(row.get("merchant_reference")).isEqualTo("INV-2026-0042");
		assertThat(consumed("saved", "none", expectedSource)).isGreaterThan(savedBefore);
	}

	@Test
	void ignoresADuplicateReferenceEvenFromAnotherTopic() throws Exception {
		String reference = uniqueReference();
		double duplicatesBefore = consumed("duplicate", "none", "EFT");

		send("pos-transactions", message(reference, 30000002));
		await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
		send("eft-transactions", message(reference, 30000002));

		await().atMost(TIMEOUT).until(() -> consumed("duplicate", "none", "EFT") > duplicatesBefore);
		assertThat(countByReference(reference)).isEqualTo(1);
		// These messages have no description or merchant reference, so both are saved as null
		var row = jdbc.queryForMap("SELECT description, merchant_reference FROM transactions WHERE reference = ?", reference);
		assertThat(row.get("description")).isNull();
		assertThat(row.get("merchant_reference")).isNull();
	}

	@Test
	void sendsMessagesThatCannotBeSavedToTheTopicsDeadLetterTopic() throws Exception {
		String badJson = "not json " + uniqueReference();
		String badClientId = uniqueReference();
		double invalidJsonBefore = consumed("rejected", "invalid-json", "DEBIT_ORDER");
		double invalidValuesBefore = consumed("rejected", "invalid-values", "DEBIT_ORDER");

		send("debit-order-transactions", badJson);
		send("debit-order-transactions", message(badClientId, 1234567));

		List<String> deadLetters = new ArrayList<>();
		try (Consumer<String, String> consumer = consumerFactory.createConsumer("test-" + UUID.randomUUID(), null)) {
			consumer.subscribe(List.of("debit-order-transactions-dlt"));
			await().atMost(TIMEOUT).until(() -> {
				for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
					deadLetters.add(record.value());
				}
				return deadLetters.contains(badJson) && deadLetters.stream().anyMatch(v -> v.contains(badClientId));
			});
		}
		assertThat(countByReference(badClientId)).isZero();
		assertThat(consumed("rejected", "invalid-json", "DEBIT_ORDER")).isGreaterThan(invalidJsonBefore);
		assertThat(consumed("rejected", "invalid-values", "DEBIT_ORDER")).isGreaterThan(invalidValuesBefore);
	}

	private void send(String topic, String payload) throws Exception {
		kafka.send(topic, payload).get();
	}

	private static String uniqueReference() {
		return "TEST-" + UUID.randomUUID();
	}

	/** A message without a description or merchant reference. */
	private static String message(String reference, int clientId) {
		return """
				{"reference":"%s","clientId":%d,"source":"SOMETHING-ELSE","amount":150.25,
				 "transactionDate":"2026-06-01T10:15:30Z","currencyCode":"ZAR","transactionType":"CREDIT"}"""
			.formatted(reference, clientId);
	}

	private static String message(String reference, int clientId, String description, String merchantReference) {
		return """
				{"reference":"%s","clientId":%d,"source":"SOMETHING-ELSE","amount":150.25,
				 "transactionDate":"2026-06-01T10:15:30Z","currencyCode":"ZAR","transactionType":"CREDIT",
				 "description":"%s","merchantReference":"%s"}"""
			.formatted(reference, clientId, description, merchantReference);
	}

	private int countByReference(String reference) {
		return jdbc.queryForObject("SELECT count(*) FROM transactions WHERE reference = ?", Integer.class, reference);
	}

	private double consumed(String result, String reason, String source) {
		return registry.counter("transactions.consumed", "result", result, "reason", reason, "source", source).count();
	}

}
