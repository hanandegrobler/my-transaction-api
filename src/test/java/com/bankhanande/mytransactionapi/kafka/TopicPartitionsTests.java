package com.bankhanande.mytransactionapi.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankhanande.mytransactionapi.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaAdmin;

@IntegrationTest
class TopicPartitionsTests {

    @Autowired
    KafkaAdmin admin;

    @Autowired
    TransactionTopicProperties topics;

    @Test
    void everyTopicAndItsDeadLetterTopicHasTheConfiguredPartitions() throws Exception {
        List<String> names = topics.names().stream()
                .flatMap(topic -> Stream.of(topic, topic + "-dlt"))
                .toList();

        try (AdminClient client = AdminClient.create(admin.getConfigurationProperties())) {
            var descriptions = client.describeTopics(names).allTopicNames().get();
            assertThat(descriptions).hasSize(names.size());
            // A rejected message goes to the same partition number it came from, so a -dlt topic needs just as many
            descriptions.forEach((name, description) -> assertThat(description.partitions())
                    .as("partitions of %s", name)
                    .hasSize(topics.partitions()));
        }
    }

    @Test
    void aTopicThatAlreadyExistsIsGivenMorePartitions() throws Exception {
        String topic = "partitions-test-" + UUID.randomUUID();

        admin.createOrModifyTopics(new NewTopic(topic, 1, (short) 1));
        admin.createOrModifyTopics(new NewTopic(topic, 3, (short) 1));

        try (AdminClient client = AdminClient.create(admin.getConfigurationProperties())) {
            assertThat(client.describeTopics(List.of(topic))
                            .allTopicNames()
                            .get()
                            .get(topic)
                            .partitions())
                    .hasSize(3);
        }
    }
}
