package com.example.mytransactionapi.kafka;

import java.util.Collection;
import java.util.Map;

import jakarta.validation.constraints.NotEmpty;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The Kafka topics that feed the service, from the app.kafka.topics.* settings: each topic name maps to the value
 * saved in the transactions.source column. The topic a message arrives on decides its source, so a domain can only
 * send transactions for itself. Each topic also gets a "-dlt" topic for rejected messages.
 */
@Validated
@ConfigurationProperties("app.kafka")
public record TransactionTopicProperties(@NotEmpty Map<String, String> topics) {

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
