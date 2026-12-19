package com.nikhil.banking.notification.notification;

import com.nikhil.banking.notification.security.AuthenticatedUser;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own notifications. The user always comes from the token. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    public record UnreadCount(long unread) {
    }

    public record MarkedRead(int updated) {
    }

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public PagedModel<NotificationResponse> list(@AuthenticationPrincipal AuthenticatedUser user,
                                                 @RequestParam(defaultValue = "false") boolean unreadOnly,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return new PagedModel<>(service.list(user.userId(), unreadOnly, page, size));
    }

    @GetMapping("/unread-count")
    public UnreadCount unreadCount(@AuthenticationPrincipal AuthenticatedUser user) {
        return new UnreadCount(service.unreadCount(user.userId()));
    }

    @PatchMapping("/{reference}/read")
    public NotificationResponse markRead(@AuthenticationPrincipal AuthenticatedUser user,
                                         @PathVariable String reference) {
        return service.markRead(user.userId(), reference);
    }

    @PostMapping("/read-all")
    public MarkedRead markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
        return new MarkedRead(service.markAllRead(user.userId()));
    }
}
