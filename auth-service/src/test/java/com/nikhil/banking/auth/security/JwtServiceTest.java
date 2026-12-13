package com.nikhil.banking.auth.security;

import com.nikhil.banking.auth.entity.Role;
import com.nikhil.banking.auth.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String KEY = "dGVzdC1vbmx5LWtleS1mb3ItdW5pdC10ZXN0cy0xMjM0NTY=";
    private static final String OTHER_KEY = "YW5vdGhlci10ZXN0LWtleS10aGF0LWlzLTMyLWJ5dGVzIQ==";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final User user = new User("nikhil", "nikhil@example.com", "hash", Role.CUSTOMER);

    private JwtService serviceAt(Instant instant, String key) {
        JwtProperties props = new JwtProperties(key, Duration.ofMinutes(15), "banking-auth-service");
        return new JwtService(props, Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void generatedTokenContainsUserClaims() {
        JwtService jwtService = serviceAt(NOW, KEY);

        Claims claims = jwtService.parseToken(jwtService.generateToken(user));

        assertThat(claims.getSubject()).isEqualTo("nikhil");
        assertThat(claims.get("role", String.class)).isEqualTo("CUSTOMER");
        assertThat(claims.getIssuer()).isEqualTo("banking-auth-service");
        assertThat(claims.getExpiration().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = serviceAt(NOW, KEY).generateToken(user);
        JwtService sixteenMinutesLater = serviceAt(NOW.plus(Duration.ofMinutes(16)), KEY);

        assertThatThrownBy(() -> sixteenMinutesLater.parseToken(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = serviceAt(NOW, OTHER_KEY).generateToken(user);

        assertThatThrownBy(() -> serviceAt(NOW, KEY).parseToken(token))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    void shortKeyFailsAtStartup() {
        String sixteenBytes = "c2hvcnQta2V5LTE2Ynl0ZQ==";

        assertThatThrownBy(() -> serviceAt(NOW, sixteenBytes))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }
}
