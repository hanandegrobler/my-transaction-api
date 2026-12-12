package com.bankhanande.mytransactionapi.kafka;

import com.bankhanande.mytransactionapi.category.service.CategoryMatcher;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.Match;
import com.bankhanande.mytransactionapi.category.service.CategoryMatcher.MatchedBy;
import com.bankhanande.mytransactionapi.transaction.dto.NewTransaction;
import com.bankhanande.mytransactionapi.transaction.repository.TransactionBatchInserter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saves the transactions that arrive on the Kafka topics. Kafka hands over messages in batches (up to
 * spring.kafka.consumer.max-poll-records), and each batch is saved with one database statement and one commit.
 *
 * <p>
 * Per message: a message that can't be parsed or fails validation is dead-lettered on its own and never holds up the
 * rest of the batch. If the database fails for a reason that retrying can't fix (such as a constraint), the batch is
 * saved one transaction at a time, so only the offending transaction is dead-lettered. Any other failure, such as the
 * database being down, is thrown, and the error handler retries the whole batch. Saving is safe to repeat, because a
 * reference that already exists is skipped.
 */
@Component
public class TransactionConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransactionConsumer.class);

    private static final Pattern MCC_FORMAT = Pattern.compile("\\d{4}");

    private enum Outcome {
        SAVED,
        DUPLICATE,
        FAILED
    }

    /** A message that was understood, and is ready to save. */
    private record Accepted(NewTransaction transaction, MatchedBy matchedBy, ConsumerRecord<?, ?> record) {}

    /** A message that was refused, and why. */
    private record Rejection(ConsumerRecord<?, ?> record, Exception exception) {}

    private final JsonMapper jsonMapper;

    private final Validator validator;

    private final TransactionBatchInserter inserter;

    private final RejectedMessageRecoverer rejectedMessages;

    private final MeterRegistry registry;

    private final TransactionTopicProperties topics;

    private final CategoryMatcher categoryMatcher;

    private final Timer saveTimer;

    private final DistributionSummary batchSize;

    public TransactionConsumer(
            JsonMapper jsonMapper,
            Validator validator,
            TransactionBatchInserter inserter,
            RejectedMessageRecoverer rejectedMessages,
            MeterRegistry registry,
            TransactionTopicProperties topics,
            CategoryMatcher categoryMatcher) {
        this.jsonMapper = jsonMapper;
        this.validator = validator;
        this.inserter = inserter;
        this.rejectedMessages = rejectedMessages;
        this.registry = registry;
        this.topics = topics;
        this.categoryMatcher = categoryMatcher;
        // Start each source's counters at zero, so the first message shows up as an increase
        for (String source : topics.sources()) {
            consumed("saved", source);
            consumed("duplicate", source);
        }
        // Same for the categorised counters: how each saved transaction got its category
        for (MatchedBy matchedBy : MatchedBy.values()) {
            categorised(matchedBy);
        }
        this.saveTimer = Timer.builder("transactions.save")
                .description("Time to save a batch of transactions from Kafka")
                .register(registry);
        this.batchSize = DistributionSummary.builder("transactions.batch.size")
                .description("Transactions saved together in one batch")
                .register(registry);
    }

    /** Listens to every topic in app.kafka.topics ("__listener" is this bean). */
    @KafkaListener(topics = "#{__listener.topicNames()}")
    public void consume(List<ConsumerRecord<String, String>> records) {
        List<Accepted> accepted = new ArrayList<>(records.size());
        List<Rejection> rejections = new ArrayList<>();
        for (ConsumerRecord<String, String> record : records) {
            try {
                accepted.add(accept(record));
            } catch (Exception ex) {
                rejections.add(new Rejection(record, ex));
            }
        }

        Outcome[] outcomes = save(accepted, rejections);
        count(accepted, outcomes);

        // Dead-letter last. If saving threw, the batch is retried and nothing has been dead-lettered twice.
        for (Rejection rejection : rejections) {
            rejectedMessages.accept(rejection.record(), rejection.exception());
        }
    }

    /** Parses, validates and categorises one message. Throws if it is not valid. */
    private Accepted accept(ConsumerRecord<String, String> record) {
        String source = topics.sourceOf(record.topic());
        TransactionMessage message = jsonMapper.readValue(record.value(), TransactionMessage.class);

        Set<ConstraintViolation<TransactionMessage>> violations = validator.validate(message);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        // The transaction matters more than its category: a malformed MCC is ignored, not rejected
        String mcc = validMcc(message);
        Match category = categoryMatcher.match(message.description(), mcc);
        NewTransaction transaction = new NewTransaction(
                message.reference(),
                message.clientId(),
                source,
                message.amount(),
                message.transactionDate(),
                message.currencyCode(),
                message.transactionType().name(),
                message.description(),
                message.merchantReference(),
                mcc,
                category.categoryId(),
                category.ruleId());
        return new Accepted(transaction, category.matchedBy(), record);
    }

    /** Saves the accepted messages, and returns what happened to each one, in the same order. */
    private Outcome[] save(List<Accepted> accepted, List<Rejection> rejections) {
        Outcome[] outcomes = new Outcome[accepted.size()];
        if (accepted.isEmpty()) {
            return outcomes;
        }
        List<NewTransaction> transactions =
                accepted.stream().map(Accepted::transaction).toList();
        batchSize.record(transactions.size());
        try {
            Set<String> saved = saveTimer.record(() -> inserter.insertAll(transactions));
            for (int i = 0; i < outcomes.length; i++) {
                // remove(), so a reference repeated inside the batch counts as saved once and a duplicate after that
                outcomes[i] = saved.remove(transactions.get(i).reference()) ? Outcome.SAVED : Outcome.DUPLICATE;
            }
        } catch (DataIntegrityViolationException ex) {
            log.warn(
                    "The database refused a batch of {} transactions ({}). Saving them one by one.",
                    transactions.size(),
                    forLog(ex.getMostSpecificCause().getMessage()));
            for (int i = 0; i < outcomes.length; i++) {
                outcomes[i] = saveOne(accepted.get(i), rejections);
            }
        }
        return outcomes;
    }

    private Outcome saveOne(Accepted accepted, List<Rejection> rejections) {
        try {
            return inserter.insertAll(List.of(accepted.transaction())).isEmpty() ? Outcome.DUPLICATE : Outcome.SAVED;
        } catch (DataIntegrityViolationException ex) {
            log.warn(
                    "The database refused transaction {}: {}",
                    forLog(accepted.transaction().reference()),
                    forLog(ex.getMostSpecificCause().getMessage()));
            rejections.add(new Rejection(accepted.record(), ex));
            return Outcome.FAILED;
        }
    }

    private void count(List<Accepted> accepted, Outcome[] outcomes) {
        int duplicates = 0;
        for (int i = 0; i < outcomes.length; i++) {
            String source = accepted.get(i).transaction().source();
            switch (outcomes[i]) {
                case SAVED -> {
                    consumed("saved", source).increment();
                    categorised(accepted.get(i).matchedBy()).increment();
                }
                case DUPLICATE -> {
                    consumed("duplicate", source).increment();
                    duplicates++;
                }
                case FAILED -> {
                    // Already counted as rejected when it is dead-lettered
                }
            }
        }
        if (duplicates > 0) {
            log.info("Ignored {} duplicate transactions in a batch of {}", duplicates, outcomes.length);
        }
    }

    public String[] topicNames() {
        return topics.names().toArray(String[]::new);
    }

    /** The message's MCC if it has 4 digits. Otherwise null, with a warning, and the transaction is still saved. */
    private String validMcc(TransactionMessage message) {
        String mcc = message.mcc();
        if (mcc == null) {
            return null;
        }
        if (!MCC_FORMAT.matcher(mcc).matches()) {
            log.warn(
                    "Ignoring invalid mcc \"{}\" on transaction {}: it must be 4 digits",
                    forLog(mcc),
                    forLog(message.reference()));
            return null;
        }
        return mcc;
    }

    /** Shortens a value from a message and replaces anything but printable ASCII, so it is safe to log. */
    private static String forLog(String value) {
        if (value == null) {
            return "";
        }
        String printable = value.replaceAll("[^\\x20-\\x7E]", "?");
        return printable.length() <= 100 ? printable : printable.substring(0, 100) + "...";
    }

    private Counter categorised(MatchedBy matchedBy) {
        return registry.counter("transactions.categorised", "matched_by", matchedBy.tag());
    }

    private Counter consumed(String result, String source) {
        return registry.counter("transactions.consumed", "result", result, "reason", "none", "source", source);
    }
}
