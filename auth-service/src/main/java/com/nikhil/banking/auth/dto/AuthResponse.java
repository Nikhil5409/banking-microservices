package com.nikhil.banking.auth.dto;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String username,
        String role
) {
    public static AuthResponse bearer(String token, long expiresIn, String username, String role) {
        return new AuthResponse(token, "Bearer", expiresIn, username, role);
    }
}
