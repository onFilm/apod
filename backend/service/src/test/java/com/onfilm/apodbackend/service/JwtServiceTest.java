package com.onfilm.apodbackend.service;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link JwtService}.
 */
class JwtServiceTest {

    private static final String SECRET = "test-secret-key-that-is-at-least-32-bytes-long!";

    /**
     * Tests generating and parsing a valid JWT token.
     */
    @Test
    void generateAndParseToken_shouldReturnUserId() {
        JwtService jwtService = new JwtService(SECRET, 3600);
        UUID userId = UUID.randomUUID();

        String token = jwtService.generateToken(userId, "user@example.com");
        Optional<UUID> parsed = jwtService.parseUserId(token);

        assertTrue(parsed.isPresent());
        assertEquals(userId, parsed.get());
        assertEquals(3600, jwtService.getExpirationSeconds());
    }

    /**
     * Tests that blank, null, or invalid tokens return empty.
     */
    @Test
    void parseUserId_whenTokenInvalidOrBlank_shouldReturnEmpty() {
        JwtService jwtService = new JwtService(SECRET, 3600);

        assertTrue(jwtService.parseUserId(null).isEmpty());
        assertTrue(jwtService.parseUserId("   ").isEmpty());
        assertTrue(jwtService.parseUserId("not-a-jwt").isEmpty());
    }
}
