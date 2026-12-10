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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

@IntegrationTest
class TransactionConsumerTests {

	private static final String TOPIC = "transactions";

	private static final String DEAD_LETTER_TOPIC = "transactions-dlt";

	private static final Duration TIMEOUT = Duration.ofSeconds(30);

	@Autowired
	KafkaTemplate<String, String> kafka;

	@Autowired
	ConsumerFactory<String, String> consumerFactory;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MeterRegistry registry;

	@Test
	void savesAValidMessage() throws Exception {
		String reference = uniqueReference();

		send(message(reference, 30000001));

		await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
		var row = jdbc.queryForMap("SELECT * FROM transactions WHERE reference = ?", reference);
		assertThat(row.get("client_id")).isEqualTo(30000001);
		assertThat(row.get("source")).isEqualTo("TEST");
		assertThat(row.get("amount").toString()).isEqualTo("150.2500");
		assertThat(row.get("currency_code")).isEqualTo("ZAR");
		assertThat(row.get("transaction_type")).isEqualTo("CREDIT");
	}

	@Test
	void ignoresADuplicateReference() throws Exception {
		String reference = uniqueReference();
		double duplicatesBefore = consumed("duplicate", "none");

		send(message(reference, 30000002));
		send(message(reference, 30000002));

		await().atMost(TIMEOUT).until(() -> consumed("duplicate", "none") > duplicatesBefore);
		assertThat(countByReference(reference)).isEqualTo(1);
	}

	@Test
	void sendsMessagesThatCannotBeSavedToTheDeadLetterTopic() throws Exception {
		String badJson = "not json " + uniqueReference();
		String badClientId = uniqueReference();
		double invalidJsonBefore = consumed("rejected", "invalid-json");
		double invalidValuesBefore = consumed("rejected", "invalid-values");

		send(badJson);
		send(message(badClientId, 1234567));

		List<String> deadLetters = new ArrayList<>();
		try (Consumer<String, String> consumer = consumerFactory.createConsumer("test-" + UUID.randomUUID(), null)) {
			consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
			await().atMost(TIMEOUT).until(() -> {
				for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
					deadLetters.add(record.value());
				}
				return deadLetters.contains(badJson) && deadLetters.stream().anyMatch(v -> v.contains(badClientId));
			});
		}
		assertThat(countByReference(badClientId)).isZero();
		assertThat(consumed("rejected", "invalid-json")).isGreaterThan(invalidJsonBefore);
		assertThat(consumed("rejected", "invalid-values")).isGreaterThan(invalidValuesBefore);
	}

	private void send(String payload) throws Exception {
		kafka.send(TOPIC, payload).get();
	}

	private static String uniqueReference() {
		return "TEST-" + UUID.randomUUID();
	}

	private static String message(String reference, int clientId) {
		return """
				{"reference":"%s","clientId":%d,"source":"TEST","amount":150.25,
				 "transactionDate":"2026-06-01T10:15:30Z","currencyCode":"ZAR","transactionType":"CREDIT"}"""
			.formatted(reference, clientId);
	}

	private int countByReference(String reference) {
		return jdbc.queryForObject("SELECT count(*) FROM transactions WHERE reference = ?", Integer.class, reference);
	}

	private double consumed(String result, String reason) {
		return registry.counter("transactions.consumed", "result", result, "reason", reason).count();
	}

}
