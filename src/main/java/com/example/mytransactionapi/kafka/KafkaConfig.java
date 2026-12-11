package com.example.mytransactionapi.kafka;

import java.util.stream.Stream;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.ConstraintViolationException;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

@Configuration
@EnableConfigurationProperties(TransactionTopicProperties.class)
public class KafkaConfig {

	/** Creates each domain's topic and its "-dlt" topic for rejected messages. */
	@Bean
	KafkaAdmin.NewTopics transactionTopics(TransactionTopicProperties topics) {
		return new KafkaAdmin.NewTopics(topics.names()
			.stream()
			.flatMap(topic -> Stream.of(topic, topic + "-dlt"))
			.map(topic -> TopicBuilder.name(topic).partitions(1).replicas(1).build())
			.toArray(NewTopic[]::new));
	}

	/**
	 * Messages that cannot be saved are retried a few times, then moved to their topic's "-dlt" topic. Malformed or
	 * invalid messages skip the retries.
	 */
	@Bean
	DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template, MeterRegistry registry,
			TransactionTopicProperties topics) {
		// Start the known reasons at zero, so the first rejection shows up as an increase
		for (String source : topics.sources()) {
			for (String reason : new String[] { "invalid-json", "invalid-values" }) {
				rejected(registry, reason, source);
			}
		}
		DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(template);
		DefaultErrorHandler handler = new DefaultErrorHandler((record, exception) -> {
			String source = topics.topics().getOrDefault(record.topic(), record.topic());
			rejected(registry, reason(exception), source).increment();
			deadLetters.accept(record, exception);
		}, new FixedBackOff(1000L, 3));
		handler.addNotRetryableExceptions(JacksonException.class, ConstraintViolationException.class);
		return handler;
	}

	private static Counter rejected(MeterRegistry registry, String reason, String source) {
		return registry.counter("transactions.consumed", "result", "rejected", "reason", reason, "source", source);
	}

	/** A short reason for the metric, such as "invalid-json". */
	private static String reason(Exception exception) {
		Throwable cause = exception;
		while (cause.getCause() != null && !(cause instanceof JacksonException)
				&& !(cause instanceof ConstraintViolationException)) {
			cause = cause.getCause();
		}
		if (cause instanceof JacksonException) {
			return "invalid-json";
		}
		if (cause instanceof ConstraintViolationException) {
			return "invalid-values";
		}
		return cause.getClass().getSimpleName();
	}
}
