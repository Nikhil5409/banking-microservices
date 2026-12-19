package com.nikhil.banking.notification;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Tokens signed the same way the auth-service signs them. */
public final class TestTokens {

    private static final String KEY = "dGVzdC1vbmx5LWtleS1mb3ItdW5pdC10ZXN0cy0xMjM0NTY=";

    private TestTokens() {
    }

    public static String bearer(long userId, String username) {
        return "Bearer " + Jwts.builder()
                .subject(username)
                .issuer("banking-auth-service")
                .claim("uid", userId)
                .claim("role", "CUSTOMER")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(KEY)))
                .compact();
    }
}
