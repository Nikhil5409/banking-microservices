package com.nikhil.banking.notification.event;

import com.nikhil.banking.notification.notification.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/** Receives transaction events. Failures are handled in {@link KafkaConsumerConfig}. */
@Component
public class TransactionEventListener {

    private final NotificationService notifications;

    public TransactionEventListener(NotificationService notifications) {
        this.notifications = notifications;
    }

    @KafkaListener(topics = "${notifications.topic}")
    public void onTransactionEvent(@Payload TransactionEvent event) {
        event.validate();
        notifications.notifyUsers(event);
    }
}
