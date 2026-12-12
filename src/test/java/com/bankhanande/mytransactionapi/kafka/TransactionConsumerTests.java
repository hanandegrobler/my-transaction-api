package com.bankhanande.mytransactionapi.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.bankhanande.mytransactionapi.IntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
    @CsvSource({"pos-transactions, POS", "eft-transactions, EFT", "debit-order-transactions, DEBIT_ORDER"})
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
        var row = jdbc.queryForMap(
                "SELECT description, merchant_reference FROM transactions WHERE reference = ?", reference);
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

    @Test
    void categorisesFromTheMccWhenThereIsNoMatchingDescription() throws Exception {
        String reference = uniqueReference();
        double before = categorised("mcc");

        send("pos-transactions", message(reference, 30000004, "Corner shop", null, "5411"));

        await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
        assertCategory(reference, "GROCERIES", "SELECT id FROM category_rules WHERE mcc_from = 5411 AND mcc_to = 5411");
        assertThat(categorised("mcc")).isGreaterThan(before);
    }

    @Test
    void categorisesFromTheDescriptionWhenThereIsNoMcc() throws Exception {
        String reference = uniqueReference();
        double before = categorised("description");

        send("debit-order-transactions", message(reference, 30000005, "Debit order NETFLIX.COM", null));

        await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
        assertCategory(
                reference,
                "ENTERTAINMENT",
                "SELECT id FROM category_rules WHERE match_type = 'DESCRIPTION_CONTAINS' AND pattern = 'NETFLIX'");
        assertThat(categorised("description")).isGreaterThan(before);
    }

    @Test
    void aDescriptionRuleBeatsTheMcc() throws Exception {
        String reference = uniqueReference();

        // Uber Eats uses the taxi MCC (4121, transport), but the description says it is food
        send("pos-transactions", message(reference, 30000006, "UBER EATS Sandton", null, "4121"));

        await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
        assertCategory(
                reference,
                "EATING_OUT",
                "SELECT id FROM category_rules WHERE match_type = 'DESCRIPTION_CONTAINS' AND pattern = 'UBER EATS'");
    }

    /** The transaction matters more than its category, so a bad MCC is ignored and never dead-lettered. */
    @ParameterizedTest
    @ValueSource(
            strings = {"54", "54111", "abcd", "54 1", "-411", "this is far longer than any real merchant category code"
            })
    void savesATransactionWithAnInvalidMccAndIgnoresTheMcc(String badMcc) throws Exception {
        String withoutDescription = uniqueReference();
        String withDescription = uniqueReference();

        send("pos-transactions", message(withoutDescription, 30000008, null, null, badMcc));
        send("pos-transactions", message(withDescription, 30000009, "Debit order NETFLIX.COM", null, badMcc));

        await().atMost(TIMEOUT)
                .until(() -> countByReference(withoutDescription) == 1 && countByReference(withDescription) == 1);
        // The bad MCC is not stored, and with nothing else to go on the transaction is uncategorised
        var row = jdbc.queryForMap(
                "SELECT t.mcc, c.code, t.category_rule_id FROM transactions t JOIN categories c "
                        + "ON c.id = t.category_id WHERE t.reference = ?",
                withoutDescription);
        assertThat(row.get("mcc")).isNull();
        assertThat(row.get("code")).isEqualTo("UNCATEGORISED");
        assertThat(row.get("category_rule_id")).isNull();
        // A matching description still categorises it
        assertCategory(
                withDescription,
                "ENTERTAINMENT",
                "SELECT id FROM category_rules WHERE match_type = 'DESCRIPTION_CONTAINS' AND pattern = 'NETFLIX'");
        assertThat(jdbc.queryForObject(
                        "SELECT mcc FROM transactions WHERE reference = ?", String.class, withDescription))
                .isNull();
    }

    @Test
    void leavesATransactionUncategorisedWhenNoRuleMatches() throws Exception {
        String reference = uniqueReference();
        double before = categorised("none");

        send("eft-transactions", message(reference, 30000007, "Gift for mom", null));

        await().atMost(TIMEOUT).until(() -> countByReference(reference) == 1);
        var row = jdbc.queryForMap(
                "SELECT c.code, t.category_rule_id FROM transactions t JOIN categories c "
                        + "ON c.id = t.category_id WHERE t.reference = ?",
                reference);
        assertThat(row.get("code")).isEqualTo("UNCATEGORISED");
        assertThat(row.get("category_rule_id")).isNull();
        assertThat(categorised("none")).isGreaterThan(before);
    }

    @Test
    void savesTheValidMessagesOfABurstWhenSomeAreInvalid() {
        List<String> references =
                IntStream.range(0, 60).mapToObj(i -> uniqueReference()).toList();
        String badJson = "not json " + uniqueReference();
        String badClientId = uniqueReference();
        List<String> burst = new ArrayList<>();
        burst.add(badJson);
        for (int i = 0; i < references.size(); i++) {
            burst.add(message(references.get(i), 30000100 + i));
            if (i == 30) {
                burst.add(message(badClientId, 1234567));
            }
        }

        sendAll("pos-transactions", burst);

        // Every valid message is saved, whatever happened to the invalid ones next to it
        await().atMost(TIMEOUT).until(() -> countWhereReferenceIn(references) == references.size());
        awaitDeadLetters("pos-transactions-dlt", badJson, badClientId);
        assertThat(countByReference(badClientId)).isZero();
    }

    @Test
    void countsRepeatsWithinOneBurstAsDuplicates() {
        String reference = uniqueReference();
        double duplicatesBefore = consumed("duplicate", "none", "EFT");

        sendAll("eft-transactions", Collections.nCopies(4, message(reference, 30000010)));

        await().atMost(TIMEOUT).until(() -> consumed("duplicate", "none", "EFT") >= duplicatesBefore + 3);
        assertThat(countByReference(reference)).isEqualTo(1);
    }

    /**
     * A message can pass validation and still be refused by the database. A NUL character is valid JSON, but Postgres
     * can't store it. The refused message is dead-lettered on its own and its neighbours are saved.
     */
    @Test
    void deadLettersOnlyTheMessageTheDatabaseRefuses() {
        List<String> references =
                IntStream.range(0, 20).mapToObj(i -> uniqueReference()).toList();
        String refused = uniqueReference();
        List<String> burst = new ArrayList<>();
        for (int i = 0; i < references.size(); i++) {
            burst.add(message(references.get(i), 30000200 + i));
            if (i == 10) {
                burst.add(message(refused, 30000299, "bad \\u0000 character", null));
            }
        }

        sendAll("debit-order-transactions", burst);

        await().atMost(TIMEOUT).until(() -> countWhereReferenceIn(references) == references.size());
        awaitDeadLetters("debit-order-transactions-dlt", refused);
        assertThat(countByReference(refused)).isZero();
    }

    /** Sends without waiting for each message, so they reach the consumer together and form a batch. */
    private void sendAll(String topic, List<String> payloads) {
        payloads.forEach(payload -> kafka.send(topic, payload));
        kafka.flush();
    }

    /** Waits until each marker appears in a message on the dead-letter topic. */
    private void awaitDeadLetters(String deadLetterTopic, String... markers) {
        List<String> deadLetters = new ArrayList<>();
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("test-" + UUID.randomUUID(), null)) {
            consumer.subscribe(List.of(deadLetterTopic));
            await().atMost(TIMEOUT).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    deadLetters.add(record.value());
                }
                return Stream.of(markers)
                        .allMatch(marker -> deadLetters.stream().anyMatch(v -> v.contains(marker)));
            });
        }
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
				 "transactionDate":"2026-06-01T10:15:30Z","currencyCode":"ZAR","transactionType":"CREDIT"}""".formatted(reference, clientId);
    }

    private static String message(String reference, int clientId, String description, String merchantReference) {
        return message(reference, clientId, description, merchantReference, null);
    }

    /** A message with the optional fields that are not null. */
    private static String message(
            String reference, int clientId, String description, String merchantReference, String mcc) {
        StringBuilder json =
                new StringBuilder("""
				{"reference":"%s","clientId":%d,"source":"SOMETHING-ELSE","amount":150.25,
				 "transactionDate":"2026-06-01T10:15:30Z","currencyCode":"ZAR","transactionType":"CREDIT"
				""".formatted(reference, clientId).strip());
        if (description != null) {
            json.append(",\"description\":\"").append(description).append("\"");
        }
        if (merchantReference != null) {
            json.append(",\"merchantReference\":\"").append(merchantReference).append("\"");
        }
        if (mcc != null) {
            json.append(",\"mcc\":\"").append(mcc).append("\"");
        }
        return json.append("}").toString();
    }

    private int countWhereReferenceIn(List<String> references) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE reference = ANY (?)", Integer.class, (Object)
                        references.toArray(String[]::new));
    }

    private int countByReference(String reference) {
        return jdbc.queryForObject("SELECT count(*) FROM transactions WHERE reference = ?", Integer.class, reference);
    }

    private double categorised(String matchedBy) {
        return registry.counter("transactions.categorised", "matched_by", matchedBy)
                .count();
    }

    /** Checks the saved category, and that the stored rule is the one the query finds. */
    private void assertCategory(String reference, String expectedCode, String ruleIdQuery) {
        var row = jdbc.queryForMap(
                "SELECT c.code, t.category_rule_id FROM transactions t JOIN categories c "
                        + "ON c.id = t.category_id WHERE t.reference = ?",
                reference);
        assertThat(row.get("code")).isEqualTo(expectedCode);
        assertThat(row.get("category_rule_id")).isEqualTo(jdbc.queryForObject(ruleIdQuery, Long.class));
    }

    private double consumed(String result, String reason, String source) {
        return registry.counter("transactions.consumed", "result", result, "reason", reason, "source", source)
                .count();
    }
}
