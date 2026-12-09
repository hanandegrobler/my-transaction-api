package com.example.mytransactionapi.kafka;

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
	DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
		DefaultErrorHandler handler = new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template),
				new FixedBackOff(1000L, 3));
		handler.addNotRetryableExceptions(JacksonException.class, ConstraintViolationException.class);
		return handler;
	}
}
