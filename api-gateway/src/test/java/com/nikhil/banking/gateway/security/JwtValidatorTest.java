package com.nikhil.banking.gateway.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtValidatorTest {

    private final JwtValidator validator =
            new JwtValidator(new JwtProperties(TestTokens.KEY, TestTokens.ISSUER));

    @Test
    void validTokenReturnsUser() {
        AuthenticatedUser user = validator.validate(TestTokens.valid(42, "nikhil", "CUSTOMER"));

        assertThat(user).isEqualTo(new AuthenticatedUser(42L, "nikhil", "CUSTOMER"));
    }

    @Test
    void expiredTokenIsRejected() {
        assertThatThrownBy(() -> validator.validate(TestTokens.expired()))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        assertThatThrownBy(() -> validator.validate(TestTokens.signedWithOtherKey()))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        assertThatThrownBy(() -> validator.validate(TestTokens.wrongIssuer()))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenWithoutRoleIsRejected() {
        assertThatThrownBy(() -> validator.validate(TestTokens.withoutRole()))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shortKeyFailsAtStartup() {
        assertThatThrownBy(() -> new JwtValidator(new JwtProperties("c2hvcnQta2V5LTE2Ynl0ZQ==", "x")))
                .isInstanceOf(IllegalStateException.class);
    }
}
