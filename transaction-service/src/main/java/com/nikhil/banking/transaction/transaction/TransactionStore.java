package com.nikhil.banking.transaction.transaction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nikhil.banking.transaction.outbox.OutboxEvent;
import com.nikhil.banking.transaction.outbox.OutboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a transaction's new state. When that state is final, the event announcing it
 * is written to the outbox in the SAME database transaction, so it is impossible to have
 * a finished transaction without its event, or an event for something that was rolled back.
 */
@Component
public class TransactionStore {

    private final TransactionRepository repository;
    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;

    public TransactionStore(TransactionRepository repository, OutboxRepository outbox, ObjectMapper objectMapper) {
        this.repository = repository;
        this.outbox = outbox;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Transaction save(Transaction tx) {
        Transaction saved = repository.saveAndFlush(tx);
        if (saved.getStatus().isTerminal()) {
            TransactionEvent event = TransactionEvent.of(saved);
            outbox.save(new OutboxEvent(event.eventId(), event.transactionReference(), toJson(event)));
        }
        return saved;
    }

    private String toJson(TransactionEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise event for " + event.transactionReference(), e);
        }
    }
}
