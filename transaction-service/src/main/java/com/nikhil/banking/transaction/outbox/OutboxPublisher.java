package com.nikhil.banking.transaction.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves events from the outbox table to Kafka, oldest first. An event is marked
 * published only after Kafka confirms it, so nothing is lost if Kafka is down.
 * <p>
 * Delivery is at-least-once: a crash between the confirmation and the update
 * sends the event again. Consumers must ignore an eventId they have already seen.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "transactions.outbox", name = "enabled", havingValue = "true")
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties properties;

    public OutboxPublisher(OutboxRepository repository, KafkaTemplate<String, String> kafka,
                           OutboxProperties properties) {
        this.repository = repository;
        this.kafka = kafka;
        this.properties = properties;
    }

    @Bean
    static NewTopic transactionEventsTopic(OutboxProperties properties) {
        return TopicBuilder.name(properties.topic()).partitions(3).build();
    }

    @Scheduled(fixedDelayString = "${transactions.outbox.interval}")
    public void publishPending() {
        for (OutboxEvent event : repository.findTop100ByPublishedAtIsNullOrderByIdAsc()) {
            if (!send(event)) {
                return; // Kafka is unavailable: keep the order and try again on the next run.
            }
            event.markPublished();
            repository.save(event);
        }
    }

    private boolean send(OutboxEvent event) {
        try {
            kafka.send(properties.topic(), event.getMessageKey(), event.getPayload())
                    .get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            log.warn("Could not publish event {}, will retry: {}", event.getEventId(), e.toString());
            return false;
        }
    }
}
