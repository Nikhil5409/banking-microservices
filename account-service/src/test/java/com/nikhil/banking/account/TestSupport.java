package com.nikhil.banking.account;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Shared test helpers: tokens signed like the auth-service's, and the test API key. */
public final class TestSupport {

    public static final String KEY = "dGVzdC1vbmx5LWtleS1mb3ItdW5pdC10ZXN0cy0xMjM0NTY=";
    public static final String INTERNAL_API_KEY = "test-internal-key-0123456789abcdef0123";

    private TestSupport() {
    }

    public static String bearer(long userId, String username) {
        String token = Jwts.builder()
                .subject(username)
                .issuer("banking-auth-service")
                .claim("uid", userId)
                .claim("role", "CUSTOMER")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(KEY)))
                .compact();
        return "Bearer " + token;
    }
}
