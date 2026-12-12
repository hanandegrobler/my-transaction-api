package com.example.mytransactionapi.kafka;

import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableConfigurationProperties(TransactionTopicProperties.class)
public class KafkaConfig {

    /**
     * Creates each domain's topic and its "-dlt" topic for rejected messages. A topic that exists with fewer partitions
     * is given more, so changing app.kafka.partitions takes effect on the next start.
     *
     * <p>
     * The "-dlt" topics need as many partitions as the topics they belong to, because a rejected message is sent to the
     * same partition number it came from.
     */
    @Bean
    KafkaAdmin.NewTopics transactionTopics(TransactionTopicProperties topics) {
        return new KafkaAdmin.NewTopics(topics.names().stream()
                .flatMap(topic -> Stream.of(topic, topic + "-dlt"))
                .map(topic -> TopicBuilder.name(topic)
                        .partitions(topics.partitions())
                        .replicas(1)
                        .build())
                .toArray(NewTopic[]::new));
    }

    /**
     * Handles a batch that fails with an error the listener doesn't deal with itself, such as the database being down.
     * The batch is retried a few times, then every message in it is moved to its topic's "-dlt" topic. Invalid messages
     * never get here: the listener dead-letters those one by one.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(RejectedMessageRecoverer recoverer) {
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3));
    }
}
