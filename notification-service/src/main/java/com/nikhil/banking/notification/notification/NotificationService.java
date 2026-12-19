package com.nikhil.banking.notification.notification;

import com.nikhil.banking.notification.error.NotFoundException;
import com.nikhil.banking.notification.event.TransactionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    /**
     * Stores the notifications for one event, all or none. Kafka can deliver an event twice, so one
     * already handled is skipped. If two copies arrive at the same moment, the unique constraint
     * rejects the second; Kafka then retries it and it is skipped here.
     */
    @Transactional
    public void notifyUsers(TransactionEvent event) {
        if (repository.existsByEventId(event.eventId())) {
            log.info("Event {} was already handled, skipping", event.eventId());
            return;
        }
        repository.saveAll(NotificationFactory.from(event));
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> list(Long userId, boolean unreadOnly, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
        Page<Notification> result = unreadOnly
                ? repository.findByUserIdAndReadAtIsNullOrderByOccurredAtDescIdDesc(userId, request)
                : repository.findByUserIdOrderByOccurredAtDescIdDesc(userId, request);
        return result.map(NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public NotificationResponse markRead(Long userId, String reference) {
        Notification notification = repository.findByReferenceAndUserId(reference, userId)
                .orElseThrow(() -> new NotFoundException("Notification not found: " + reference));
        notification.markRead();
        return NotificationResponse.from(notification);
    }

    @Transactional
    public int markAllRead(Long userId) {
        return repository.markAllRead(userId, Instant.now());
    }
}
