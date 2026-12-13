package com.bankhanande.mytransactionapi.kafka;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.ConstraintViolationException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

/**
 * Moves a message that can't be saved to its topic's "-dlt" topic and counts it as rejected. Used by the listener for
 * messages it finds invalid, and by the error handler for batches that still fail after their retries.
 */
@Component
public class RejectedMessageRecoverer implements ConsumerRecordRecoverer {

    private final DeadLetterPublishingRecoverer deadLetters;

    private final MeterRegistry registry;

    private final TransactionTopicProperties topics;

    public RejectedMessageRecoverer(
            KafkaTemplate<String, String> template, MeterRegistry registry, TransactionTopicProperties topics) {
        this.deadLetters = new DeadLetterPublishingRecoverer(template);
        this.registry = registry;
        this.topics = topics;
        // Start the known reasons at zero, so the first rejection shows up as an increase
        for (String source : topics.sources()) {
            for (String reason : new String[] {"invalid-json", "invalid-values"}) {
                rejected(reason, source);
            }
        }
    }

    @Override
    public void accept(ConsumerRecord<?, ?> record, Exception exception) {
        String source = topics.topics().getOrDefault(record.topic(), record.topic());
        rejected(reason(exception), source).increment();
        deadLetters.accept(record, exception);
    }

    private Counter rejected(String reason, String source) {
        return registry.counter("transactions.consumed", "result", "rejected", "reason", reason, "source", source);
    }

    /** A short reason for the metric, such as "invalid-json". */
    static String reason(Throwable exception) {
        Throwable cause = exception;
        while (cause.getCause() != null
                && !(cause instanceof JacksonException)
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
