package com.onfilm.apodbackend.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and verifies HS256 JWT access tokens stored in an HttpOnly cookie.
 */
@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationSeconds;

    /**
     * Creates a new {@link JwtService}.
     *
     * @param secret            HMAC-SHA256 secret (at least 32 UTF-8 bytes).
     * @param expirationSeconds Token lifetime in seconds.
     */
    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-seconds:86400}") long expirationSeconds) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = expirationSeconds;
    }

    /**
     * Generates a signed JWT for the given user.
     *
     * @param userId User identifier.
     * @param email  User email claim.
     * @return Compact JWT string.
     */
    public String generateToken(UUID userId, String email) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("email", email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Parses and validates a JWT, returning the authenticated user ID if valid.
     *
     * @param token Compact JWT string.
     * @return User ID when valid and unexpired; otherwise empty.
     */
    public Optional<UUID> parseUserId(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.of(UUID.fromString(claims.getSubject()));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /**
     * Returns configured token expiration in seconds.
     *
     * @return Expiration seconds.
     */
    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}
