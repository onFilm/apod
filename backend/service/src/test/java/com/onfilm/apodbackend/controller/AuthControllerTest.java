package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.config.JacksonConfig;
import com.onfilm.apodbackend.dto.AuthRequest;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.model.UserAccount;
import com.onfilm.apodbackend.service.AuthService;
import com.onfilm.apodbackend.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AuthController}.
 */
@WebFluxTest(AuthController.class)
@Import({CookieAuthFilter.class, JacksonConfig.class})
class AuthControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private AuthService authService;

    @MockBean
    private JwtService jwtService;

    /**
     * Tests signup returns 201 and sets HttpOnly access_token cookie.
     */
    @Test
    void signup_shouldReturnCreatedWithCookie() {
        UUID userId = UUID.randomUUID();
        UserAccount user = new UserAccount(userId, "a@example.com", "hash", Instant.now());
        when(authService.signup("a@example.com", "secret123")).thenReturn(user);
        when(jwtService.generateToken(userId, "a@example.com")).thenReturn("jwt-token");
        when(jwtService.getExpirationSeconds()).thenReturn(86400L);

        webTestClient.post().uri("/api/v1/auth/signup")
                .bodyValue(new AuthRequest("a@example.com", "secret123"))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueMatches("Set-Cookie", ".*access_token=jwt-token.*")
                .expectHeader().valueMatches("Set-Cookie", ".*HttpOnly.*")
                .expectBody()
                .jsonPath("$.email").isEqualTo("a@example.com");
    }

    /**
     * Tests login returns 200 and sets HttpOnly access_token cookie.
     */
    @Test
    void login_shouldReturnOkWithCookie() {
        UUID userId = UUID.randomUUID();
        UserAccount user = new UserAccount(userId, "a@example.com", "hash", Instant.now());
        when(authService.login("a@example.com", "secret123")).thenReturn(user);
        when(jwtService.generateToken(userId, "a@example.com")).thenReturn("jwt-token");
        when(jwtService.getExpirationSeconds()).thenReturn(86400L);

        webTestClient.post().uri("/api/v1/auth/login")
                .bodyValue(new AuthRequest("a@example.com", "secret123"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches("Set-Cookie", ".*access_token=jwt-token.*")
                .expectBody()
                .jsonPath("$.id").isEqualTo(userId.toString());
    }

    /**
     * Tests logout clears the access_token cookie.
     */
    @Test
    void logout_shouldClearCookie() {
        webTestClient.post().uri("/api/v1/auth/logout")
                .exchange()
                .expectStatus().isNoContent()
                .expectHeader().valueMatches("Set-Cookie", ".*Max-Age=0.*");
    }

    /**
     * Tests /me returns the authenticated user profile.
     */
    @Test
    void me_withValidCookie_shouldReturnUser() {
        UUID userId = UUID.randomUUID();
        UserAccount user = new UserAccount(userId, "a@example.com", "hash", Instant.now());
        when(jwtService.parseUserId("jwt-token")).thenReturn(Optional.of(userId));
        when(authService.getUser(userId)).thenReturn(user);

        webTestClient.get().uri("/api/v1/auth/me")
                .cookie("access_token", "jwt-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.email").isEqualTo("a@example.com");
    }
}
