package com.payflow.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-key-at-least-32-bytes-long";

    @Test
    void generateAndParseClaimsSuccessfully() {
        JwtService jwtService = new JwtService(SECRET, 60_000L);

        String token = jwtService.generateToken(42L, "alice@example.com", "USER");

        assertThat(jwtService.extractEmail(token)).isEqualTo("alice@example.com");
        assertThat(jwtService.extractUserId(token)).isEqualTo(42L);
        assertThat(jwtService.extractRole(token)).isEqualTo("USER");
        assertThat(jwtService.isValid(token, "alice@example.com")).isTrue();
        assertThat(jwtService.isValid(token, "other@example.com")).isFalse();
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtService("too-short", 60_000L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void rejectsExpiredToken() {
        JwtService expiredService = new JwtService(SECRET, -1_000L);
        String token = expiredService.generateToken(1L, "alice@example.com", "USER");

        assertThat(expiredService.isValid(token, "alice@example.com")).isFalse();
    }

    @Test
    void rejectsTamperedToken() {
        JwtService jwtService = new JwtService(SECRET, 60_000L);
        String token = jwtService.generateToken(1L, "alice@example.com", "USER");
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("aa") ? "bb" : "aa");

        assertThat(jwtService.isValid(tampered, "alice@example.com")).isFalse();
        assertThatThrownBy(() -> jwtService.parseClaims(tampered))
                .isInstanceOf(JwtException.class);
    }
}
