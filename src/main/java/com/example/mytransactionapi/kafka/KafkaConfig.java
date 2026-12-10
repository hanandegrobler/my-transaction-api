package com.example.mytransactionapi.kafka;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.ConstraintViolationException;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

@Configuration
public class KafkaConfig {

	@Bean
	NewTopic transactionsTopic(@Value("${app.kafka.topic}") String topic) {
		return TopicBuilder.name(topic).partitions(1).replicas(1).build();
	}

	@Bean
	NewTopic transactionsDeadLetterTopic(@Value("${app.kafka.topic}") String topic) {
		return TopicBuilder.name(topic + "-dlt").partitions(1).replicas(1).build();
	}

	/**
	 * Messages that cannot be saved are retried a few times, then moved to the
	 * "<topic>-dlt" topic. Malformed or invalid messages skip the retries.
	 */
	@Bean
	DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template, MeterRegistry registry) {
		// Start the known reasons at zero, so the first rejection shows up as an increase
		for (String reason : new String[] { "invalid-json", "invalid-values" }) {
			registry.counter("transactions.consumed", "result", "rejected", "reason", reason);
		}
		DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(template);
		DefaultErrorHandler handler = new DefaultErrorHandler((record, exception) -> {
			registry.counter("transactions.consumed", "result", "rejected", "reason", reason(exception)).increment();
			deadLetters.accept(record, exception);
		}, new FixedBackOff(1000L, 3));
		handler.addNotRetryableExceptions(JacksonException.class, ConstraintViolationException.class);
		return handler;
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
