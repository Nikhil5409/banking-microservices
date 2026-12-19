package com.nikhil.banking.transaction.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nikhil.banking.transaction.client.AccountGateway;
import com.nikhil.banking.transaction.client.AccountRejectedException;
import com.nikhil.banking.transaction.client.AccountServiceUnavailableException;
import com.nikhil.banking.transaction.transaction.Transaction;
import com.nikhil.banking.transaction.transaction.TransactionProcessor;
import com.nikhil.banking.transaction.transaction.TransactionRepository;
import com.nikhil.banking.transaction.transaction.TransactionStatus;
import com.nikhil.banking.transaction.transaction.TransactionStore;
import com.nikhil.banking.transaction.transaction.TransactionType;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "transactions.outbox.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:bank_outbox;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@EmbeddedKafka(partitions = 3, topics = "banking.transactions.v1")
class OutboxIntegrationTest {

    private static final String TOPIC = "banking.transactions.v1";

    @MockitoBean
    private AccountGateway accounts;
    @Autowired
    private TransactionProcessor processor;
    @Autowired
    private TransactionStore store;
    @Autowired
    private TransactionRepository transactions;
    @Autowired
    private OutboxRepository outbox;
    @Autowired
    private OutboxPublisher publisher;
    @Autowired
    private OutboxProperties properties;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private EmbeddedKafkaBroker broker;

    @BeforeEach
    void reset() {
        outbox.deleteAll();
        transactions.deleteAll();
    }

    @Test
    void finishedTransferIsPublishedOnce() throws Exception {
        Transaction tx = processor.process(newTransfer().getId());

        publisher.publishPending();
        publisher.publishPending(); // nothing left to send

        List<ConsumerRecord<String, String>> records = recordsFor(tx.getReference());
        assertThat(records).hasSize(1);
        JsonNode event = objectMapper.readTree(records.getFirst().value());
        assertThat(event.get("transactionReference").asText()).isEqualTo(tx.getReference());
        assertThat(event.get("type").asText()).isEqualTo("TRANSFER");
        assertThat(event.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(event.get("initiatedBy").asLong()).isEqualTo(1);
        assertThat(event.get("toOwnerId").asLong()).isEqualTo(2);
        assertThat(event.get("amount").decimalValue()).isEqualByComparingTo("75.00");
        assertThat(event.get("occurredAt").isTextual()).as("ISO-8601 timestamp").isTrue();
        assertThat(outbox.findAll()).allMatch(e -> e.getPublishedAt() != null);
    }

    @Test
    void failedTransactionIsAnnouncedToo() throws Exception {
        when(accounts.debit(any(), any(), any())).thenThrow(new AccountRejectedException(422, "Insufficient funds"));

        processor.process(newTransfer().getId());

        JsonNode event = objectMapper.readTree(outbox.findAll().getFirst().getPayload());
        assertThat(event.get("status").asText()).isEqualTo("FAILED");
        assertThat(event.get("failureReason").asText()).isEqualTo("Insufficient funds");
    }

    @Test
    void unfinishedTransactionHasNoEvent() {
        when(accounts.credit(any(), any(), any()))
                .thenThrow(new AccountServiceUnavailableException("down", null));

        Transaction tx = processor.process(newTransfer().getId());

        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.DEBITED);
        assertThat(outbox.count()).isZero();
    }

    @Test
    void onlyOneEventWhenTwoWorkersFinishTheSameTransaction() {
        Long id = newTransfer().getId();
        Transaction first = transactions.findById(id).orElseThrow();
        Transaction second = transactions.findById(id).orElseThrow();
        first.markFailed("no");
        second.markFailed("no");

        store.save(first);

        assertThatThrownBy(() -> store.save(second)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(outbox.count()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void eventIsKeptWhileKafkaIsDownAndSentLater() {
        Transaction tx = processor.process(newTransfer().getId());
        KafkaTemplate<String, String> broken = mock(KafkaTemplate.class);
        when(broken.send(eq(TOPIC), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        new OutboxPublisher(outbox, broken, properties).publishPending();
        assertThat(outbox.findAll()).singleElement().matches(e -> e.getPublishedAt() == null);

        publisher.publishPending();
        assertThat(recordsFor(tx.getReference())).hasSize(1);
    }

    private Transaction newTransfer() {
        return transactions.save(new Transaction(TransactionType.TRANSFER, "100000000001", "100000000002", 2L,
                new BigDecimal("75.00"), "INR", 1L, UUID.randomUUID().toString(), "hash"));
    }

    /** Reads the whole topic with a fresh consumer and keeps the records with this key. */
    private List<ConsumerRecord<String, String>> recordsFor(String key) {
        var config = KafkaTestUtils.consumerProps("test-" + UUID.randomUUID(), "false", broker);
        config.put("auto.offset.reset", "earliest");
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                config, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, TOPIC);
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(200)).records(TOPIC).forEach(r -> {
                    if (key.equals(r.key())) {
                        found.add(r);
                    }
                });
            }
        }
        return found;
    }
}
