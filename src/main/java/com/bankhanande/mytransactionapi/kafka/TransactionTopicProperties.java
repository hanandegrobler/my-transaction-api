package com.bankhanande.mytransactionapi.kafka;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import java.util.Collection;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The Kafka topics that feed the service, from the app.kafka.topics.* settings: each topic name maps to the value
 * saved in the transactions.source column. The topic a message arrives on decides its source, so a domain can only
 * send transactions for itself. Each topic also gets a "-dlt" topic for rejected messages. Every topic is created with
 * app.kafka.partitions partitions: Kafka can run one consumer thread per partition, so this caps how many messages can
 * be saved in parallel.
 */
@Validated
@ConfigurationProperties("app.kafka")
public record TransactionTopicProperties(
        @NotEmpty Map<String, String> topics,
        @DefaultValue("3") @Min(1) int partitions) {

    public Collection<String> names() {
        return topics.keySet();
    }

    public Collection<String> sources() {
        return topics.values();
    }

    public String sourceOf(String topic) {
        String source = topics.get(topic);
        if (source == null) {
            throw new IllegalArgumentException("No source configured for topic " + topic);
        }
        return source;
    }
}
