package com.nikhil.banking.notification.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.kafka.support.converter.RecordMessageConverter;
import org.springframework.kafka.support.converter.StringJsonMessageConverter;

@Configuration
public class KafkaConsumerConfig {

    /** Same definition as in transaction-service, so either service can start first. */
    @Bean
    NewTopic transactionEventsTopic(EventProperties properties) {
        return TopicBuilder.name(properties.topic()).partitions(3).build();
    }

    @Bean
    NewTopic deadLetterTopic(EventProperties properties) {
        return TopicBuilder.name(properties.deadLetterTopic()).partitions(1).build();
    }

    /** Turns the JSON text into the listener method's parameter type. */
    @Bean
    RecordMessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new StringJsonMessageConverter(objectMapper);
    }

    /**
     * When handling an event fails, retry with growing pauses (the database may be down for a moment).
     * If it still fails, move it to the dead-letter topic so it doesn't block the events behind it.
     * Broken events (bad JSON, missing fields) go there at once: retrying can't fix them.
     */
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<Object, Object> template, EventProperties properties) {
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (record, exception) -> new TopicPartition(properties.deadLetterTopic(), 0));

        var backOff = new ExponentialBackOffWithMaxRetries(properties.retry().maxRetries());
        backOff.setInitialInterval(properties.retry().initialInterval().toMillis());
        backOff.setMultiplier(properties.retry().multiplier());
        backOff.setMaxInterval(properties.retry().maxInterval().toMillis());

        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(InvalidEventException.class);
        return handler;
    }
}
