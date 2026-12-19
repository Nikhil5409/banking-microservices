package com.nikhil.banking.notification.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;

@Component
public class JwtValidator {

    private static final int MIN_KEY_BYTES = 32;

    private final SecretKey key;
    private final String issuer;

    public JwtValidator(JwtProperties properties) {
        byte[] keyBytes = Decoders.BASE64.decode(properties.secret());
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("security.jwt.secret must be a Base64 key of at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.issuer = properties.issuer();
    }

    /**
     * Checks signature, expiry and issuer.
     *
     * @throws JwtException if the token is not valid for any reason
     */
    public AuthenticatedUser validate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String username = claims.getSubject();
        String role = claims.get("role", String.class);
        Number uid = claims.get("uid", Number.class);

        if (username == null || role == null || uid == null) {
            throw new JwtException("Token is missing required claims");
        }
        return new AuthenticatedUser(uid.longValue(), username, role);
    }
}
