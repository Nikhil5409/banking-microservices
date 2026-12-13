package com.nikhil.banking.auth.security;

import com.nikhil.banking.auth.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private static final int MIN_KEY_BYTES = 32; // HS256 needs at least 256 bits

    private final SecretKey signingKey;
    private final Duration expiration;
    private final String issuer;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        byte[] keyBytes = Decoders.BASE64.decode(properties.secret());
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "security.jwt.secret must be a Base64 key of at least 32 bytes "
                            + "(generate one with: openssl rand -base64 32)");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expiration = properties.expiration();
        this.issuer = properties.issuer();
        this.clock = clock;
    }

    public String generateToken(User user) {
        Instant now = clock.instant();

        return Jwts.builder()
                .subject(user.getUsername())
                .issuer(issuer)
                .claim("uid", user.getId())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiration)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Verifies the signature, expiry and issuer, then returns the claims.
     * Throws a {@link io.jsonwebtoken.JwtException} if the token is not valid.
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getExpirationSeconds() {
        return expiration.toSeconds();
    }
}
