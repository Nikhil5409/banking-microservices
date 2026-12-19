package com.nikhil.banking.transaction.transaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One deposit, withdrawal or transfer, and how far it has got.
 * The row is saved BEFORE any money moves and updated after every step,
 * so if this service crashes half-way, the recovery job knows exactly
 * where to continue.
 */
@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public id shown to users (the database id is never exposed). */
    @Column(nullable = false, unique = true, updatable = false, length = 36)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "from_account_number", updatable = false, length = 12)
    private String fromAccountNumber;

    @Column(name = "to_account_number", updatable = false, length = 12)
    private String toAccountNumber;

    /** Who owns the receiving account (null for withdrawals); they are notified of incoming money. */
    @Column(name = "to_owner_id", updatable = false)
    private Long toOwnerId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "initiated_by", nullable = false, updatable = false)
    private Long initiatedBy;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 64)
    private String idempotencyKey;

    /** Fingerprint of the request, to spot an idempotency key reused for a different request. */
    @Column(name = "request_hash", nullable = false, updatable = false, length = 64)
    private String requestHash;

    @Column(name = "failure_reason")
    private String failureReason;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Transaction() {
        // required by JPA
    }

    public Transaction(TransactionType type, String fromAccountNumber, String toAccountNumber, Long toOwnerId,
                       BigDecimal amount, String currency, Long initiatedBy,
                       String idempotencyKey, String requestHash) {
        this.reference = UUID.randomUUID().toString();
        this.type = type;
        this.status = TransactionStatus.PENDING;
        this.fromAccountNumber = fromAccountNumber;
        this.toAccountNumber = toAccountNumber;
        this.toOwnerId = toOwnerId;
        this.amount = amount;
        this.currency = currency;
        this.initiatedBy = initiatedBy;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    // ---- state transitions (each one checks it is allowed from the current state) ----

    public void markDebited() {
        requireStatus(TransactionStatus.PENDING);
        requireType(TransactionType.TRANSFER);
        status = TransactionStatus.DEBITED;
    }

    public void markCompleted() {
        if (type == TransactionType.TRANSFER) {
            requireStatus(TransactionStatus.DEBITED);
        } else {
            requireStatus(TransactionStatus.PENDING);
        }
        status = TransactionStatus.COMPLETED;
    }

    public void markFailed(String reason) {
        requireStatus(TransactionStatus.PENDING);
        status = TransactionStatus.FAILED;
        failureReason = truncate(reason);
    }

    public void startCompensation(String reason) {
        requireStatus(TransactionStatus.DEBITED);
        status = TransactionStatus.COMPENSATING;
        failureReason = truncate(reason);
    }

    public void markCompensated() {
        requireStatus(TransactionStatus.COMPENSATING);
        status = TransactionStatus.COMPENSATED;
    }

    public void markReversalFailed(String reason) {
        requireStatus(TransactionStatus.COMPENSATING);
        status = TransactionStatus.REVERSAL_FAILED;
        failureReason = truncate(failureReason + "; refund rejected: " + reason);
    }

    /**
     * Reference sent to account-service for one step of this transaction.
     * Because it is the same every time the step is retried, account-service
     * applies the step at most once.
     */
    public String ledgerReference(String step) {
        return "TX-" + id + "-" + step;
    }

    private void requireStatus(TransactionStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Transaction " + reference + " is " + status + ", expected " + expected);
        }
    }

    private void requireType(TransactionType expected) {
        if (type != expected) {
            throw new IllegalStateException("Transaction " + reference + " is a " + type + ", expected " + expected);
        }
    }

    private static String truncate(String text) {
        return text == null || text.length() <= 255 ? text : text.substring(0, 255);
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public String getFromAccountNumber() {
        return fromAccountNumber;
    }

    public String getToAccountNumber() {
        return toAccountNumber;
    }

    public Long getToOwnerId() {
        return toOwnerId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public Long getInitiatedBy() {
        return initiatedBy;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
