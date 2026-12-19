package com.nikhil.banking.notification.security;

/** The end user making the request, as proven by a valid JWT. */
public record AuthenticatedUser(Long userId, String username, String role) {
}
