package com.nikhil.banking.notification.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One message for one user about one event. */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public id shown to users (the database id is never exposed). */
    @Column(nullable = false, unique = true, updatable = false, length = 36)
    private String reference;

    @Column(name = "event_id", nullable = false, updatable = false, length = 36)
    private String eventId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private NotificationType type;

    @Column(nullable = false, updatable = false, length = 100)
    private String title;

    @Column(nullable = false, updatable = false, length = 500)
    private String message;

    @Column(name = "transaction_reference", nullable = false, updatable = false, length = 36)
    private String transactionReference;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "read_at")
    private Instant readAt;

    protected Notification() {
        // required by JPA
    }

    public Notification(String eventId, Long userId, NotificationType type, String title, String message,
                        String transactionReference, Instant occurredAt) {
        this.reference = UUID.randomUUID().toString();
        this.eventId = eventId;
        this.userId = userId;
        this.type = type;
        this.title = title;
        this.message = message;
        this.transactionReference = transactionReference;
        this.occurredAt = occurredAt;
    }

    /** Keeps the first read time if it was already read. */
    public void markRead() {
        if (readAt == null) {
            readAt = Instant.now();
        }
    }

    public String getReference() {
        return reference;
    }

    public Long getUserId() {
        return userId;
    }

    public NotificationType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getMessage() {
        return message;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getReadAt() {
        return readAt;
    }
}
