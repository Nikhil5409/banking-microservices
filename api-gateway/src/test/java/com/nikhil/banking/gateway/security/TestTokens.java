package com.nikhil.banking.gateway.security;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Builds tokens the same way the auth-service does, for tests. */
final class TestTokens {

    static final String KEY = "dGVzdC1vbmx5LWtleS1mb3ItdW5pdC10ZXN0cy0xMjM0NTY=";
    static final String OTHER_KEY = "YW5vdGhlci10ZXN0LWtleS10aGF0LWlzLTMyLWJ5dGVzIQ==";
    static final String ISSUER = "banking-auth-service";

    private TestTokens() {
    }

    static String valid(long userId, String username, String role) {
        return builder(KEY, ISSUER, Instant.now().plus(Duration.ofMinutes(15)))
                .claim("uid", userId).claim("role", role).subject(username).compact();
    }

    static String expired() {
        return builder(KEY, ISSUER, Instant.now().minus(Duration.ofMinutes(1)))
                .claim("uid", 1).claim("role", "CUSTOMER").subject("nikhil").compact();
    }

    static String signedWithOtherKey() {
        return builder(OTHER_KEY, ISSUER, Instant.now().plus(Duration.ofMinutes(15)))
                .claim("uid", 1).claim("role", "CUSTOMER").subject("nikhil").compact();
    }

    static String wrongIssuer() {
        return builder(KEY, "someone-else", Instant.now().plus(Duration.ofMinutes(15)))
                .claim("uid", 1).claim("role", "CUSTOMER").subject("nikhil").compact();
    }

    static String withoutRole() {
        return builder(KEY, ISSUER, Instant.now().plus(Duration.ofMinutes(15)))
                .claim("uid", 1).subject("nikhil").compact();
    }

    private static JwtBuilder builder(String base64Key, String issuer, Instant expiry) {
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Key));
        return Jwts.builder()
                .issuer(issuer)
                .issuedAt(new Date())
                .expiration(Date.from(expiry))
                .signWith(key);
    }
}
