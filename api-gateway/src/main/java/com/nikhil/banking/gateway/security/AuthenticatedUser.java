package com.nikhil.banking.gateway.security;

/** The caller, as proven by a valid JWT. */
public record AuthenticatedUser(Long userId, String username, String role) {
}
