package com.bankhanande.mytransactionapi.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.bankhanande.mytransactionapi.IntegrationTest;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * Measures how fast the service turns Kafka messages into saved transactions, against throwaway Postgres and Kafka
 * containers. It is switched off by default so it doesn't slow the normal build. Run it with:
 *
 * <pre>
 * ./mvnw test -Dtest=ThroughputLoadTest -DloadTest=true [-DloadTest.messages=100000]
 * </pre>
 *
 * The messages are spread over the three topics, with a mix of descriptions and MCCs, and 2% of them repeat an earlier
 * reference, so the duplicate path is measured too. The clock runs from the first send until every unique transaction
 * is in the database. The result is printed and written to target/load-test-result.txt.
 */
@IntegrationTest
@EnabledIfSystemProperty(named = "loadTest", matches = "true")
class ThroughputLoadTest {

    private static final int MESSAGES = Integer.getInteger("loadTest.messages", 20_000);

    private static final List<String> TOPICS =
            List.of("pos-transactions", "eft-transactions", "debit-order-transactions");

    private static final List<String> DESCRIPTIONS = List.of(
            "Checkers Sandton",
            "UBER EATS Rosebank",
            "Debit order NETFLIX.COM",
            "Engen Midrand",
            "Corner shop",
            "Salary December",
            "Discovery Health",
            "Gift");

    private static final List<String> MCCS = List.of("5411", "5812", "4121", "5541", "5999", "9999", "7832");

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MeterRegistry registry;

    @Test
    void measureThroughput() throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);
        ThreadLocalRandom random = ThreadLocalRandom.current();

        long expectedUnique = 0;
        long start = System.nanoTime();
        for (int i = 0; i < MESSAGES; i++) {
            // Every 50th message repeats the reference of the one before it
            boolean duplicate = i % 50 == 49;
            if (!duplicate) {
                expectedUnique++;
            }
            String reference = "LOAD-" + run + "-" + (duplicate ? i - 1 : i);
            String topic = TOPICS.get(i % TOPICS.size());
            kafka.send(
                    topic,
                    payload(
                            reference,
                            10_000_000 + random.nextInt(90_000_000),
                            DESCRIPTIONS.get(random.nextInt(DESCRIPTIONS.size())),
                            MCCS.get(random.nextInt(MCCS.size())),
                            random.nextInt(1, 500_000)));
        }
        kafka.flush();
        long producedAt = System.nanoTime();

        long unique = expectedUnique;
        String pattern = "LOAD-" + run + "-%";
        await().atMost(Duration.ofMinutes(20))
                .pollInterval(Duration.ofMillis(250))
                .until(() -> jdbc.queryForObject(
                                "SELECT count(*) FROM transactions WHERE reference LIKE ?", Long.class, pattern)
                        >= unique);
        long finishedAt = System.nanoTime();

        double produceSeconds = (producedAt - start) / 1e9;
        double totalSeconds = (finishedAt - start) / 1e9;
        long saved =
                jdbc.queryForObject("SELECT count(*) FROM transactions WHERE reference LIKE ?", Long.class, pattern);
        long uncategorised = jdbc.queryForObject("""
				SELECT count(*) FROM transactions t JOIN categories c ON c.id = t.category_id
				WHERE t.reference LIKE ? AND c.code = 'UNCATEGORISED'""", Long.class, pattern);
        DistributionSummary batchSize = registry.find("transactions.batch.size").summary();

        String report = String.format(
                Locale.ROOT,
                """
				Throughput load test
				  messages sent:            %,d (%,d unique, %,d repeated references)
				  rows saved:               %,d (%,d uncategorised)
				  time to send:             %.1f s
				  time until all saved:     %.1f s
				  throughput (end to end):  %,.0f messages/s
				  batch size:               %s
				""",
                MESSAGES,
                expectedUnique,
                MESSAGES - expectedUnique,
                saved,
                uncategorised,
                produceSeconds,
                totalSeconds,
                MESSAGES / totalSeconds,
                batchSize == null
                        ? "not measured (one message per insert)"
                        : String.format(Locale.ROOT, "average %.0f, largest %.0f", batchSize.mean(), batchSize.max()));
        System.out.println("\n" + report);
        Files.writeString(Path.of("target", "load-test-result.txt"), report);

        assertThat(saved).isEqualTo(expectedUnique);
    }

    private static String payload(String reference, int clientId, String description, String mcc, int cents) {
        return """
				{"reference":"%s","clientId":%d,"amount":%d.%02d,"transactionDate":"2026-12-12T10:15:30Z",\
				"currencyCode":"ZAR","transactionType":"DEBIT","description":"%s","merchantReference":"INV-%d",\
				"mcc":"%s"}""".formatted(reference, clientId, cents / 100, cents % 100, description, clientId, mcc);
    }
}
