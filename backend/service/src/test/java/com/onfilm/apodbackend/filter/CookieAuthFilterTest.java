package com.onfilm.apodbackend.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@link CookieAuthFilter} class.
 */
@ExtendWith(MockitoExtension.class)
class CookieAuthFilterTest {

    private WebTestClient webTestClient;

    @Mock
    private SessionService sessionService;

    @Mock
    private ObjectMapper objectMapper;

    /**
     * Test controller simulating protected and public routes.
     */
    @RestController
    @CrossOrigin(origins = "http://example.com")
    static class TestController {
        @GetMapping("/test")
        public Mono<String> testEndpoint() {
            return Mono.just("success");
        }

        @GetMapping("/api/v1/authenticate")
        public Mono<String> authEndpoint() {
            return Mono.just("auth");
        }

        @GetMapping("/actuator/health")
        public Mono<String> healthEndpoint() {
            return Mono.just("{\"status\":\"UP\"}");
        }

        @GetMapping("/swagger-ui/index.html")
        public Mono<String> swaggerEndpoint() {
            return Mono.just("swagger");
        }
    }

    @BeforeEach
    void setUp() {
        CookieAuthFilter cookieAuthFilter = new CookieAuthFilter(objectMapper, sessionService);
        webTestClient = WebTestClient.bindToController(new TestController())
                .webFilter(cookieAuthFilter)
                .build();
    }

    /**
     * Tests that requests with a valid session cookie pass through.
     */
    @Test
    void filter_whenRequestHasValidSessionCookie_shouldAllowRequest() {
        when(sessionService.isValidSession("valid-session-id")).thenReturn(true);

        webTestClient.get().uri("/test")
                .cookie("session-id", "valid-session-id")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("success");
    }

    /**
     * Tests that requests without a session cookie receive HTTP 401.
     *
     * @throws JsonProcessingException if JSON serialization fails
     */
    @Test
    void filter_whenRequestHasNoSessionCookie_shouldReturnUnauthorized() throws JsonProcessingException {
        when(objectMapper.writeValueAsBytes(any())).thenReturn(
                "{\"error\":\"Unauthorized\",\"message\":\"A valid session-id cookie is required to access this endpoint.\"}".getBytes());

        webTestClient.get().uri("/test")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.error").isEqualTo("Unauthorized")
                .jsonPath("$.message").isEqualTo("A valid session-id cookie is required to access this endpoint.");
    }

    /**
     * Tests that requests with an invalid session cookie receive HTTP 401.
     *
     * @throws JsonProcessingException if JSON serialization fails
     */
    @Test
    void filter_whenRequestHasInvalidSessionCookie_shouldReturnUnauthorized() throws JsonProcessingException {
        when(sessionService.isValidSession("invalid-session-id")).thenReturn(false);
        when(objectMapper.writeValueAsBytes(any())).thenReturn(
                "{\"error\":\"Unauthorized\",\"message\":\"A valid session-id cookie is required to access this endpoint.\"}".getBytes());

        webTestClient.get().uri("/test")
                .cookie("session-id", "invalid-session-id")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * Tests that /api/v1/authenticate is accessible without a cookie.
     */
    @Test
    void filter_whenRequestIsForAuthEndpoint_shouldAllowRequestWithoutCookie() {
        webTestClient.get().uri("/api/v1/authenticate")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("auth");
    }

    /**
     * Tests that /actuator/health is accessible without a cookie.
     */
    @Test
    void filter_whenRequestIsForHealthEndpoint_shouldAllowRequestWithoutCookie() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("{\"status\":\"UP\"}");
    }

    /**
     * Tests that Swagger UI routes are accessible without a cookie.
     */
    @Test
    void filter_whenRequestIsForSwaggerPrefix_shouldAllowRequestWithoutCookie() {
        webTestClient.get().uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("swagger");
    }

    /**
     * Tests that OPTIONS preflight requests pass through without a cookie.
     */
    @Test
    void filter_whenRequestIsOptions_shouldAllowRequestWithoutCookie() {
        webTestClient.options().uri("http://localhost/test")
                .header("Access-Control-Request-Method", "GET")
                .header("Origin", "http://example.com")
                .exchange()
                .expectStatus().isOk();
    }

    /**
     * Tests that JSON serialization errors return HTTP 500.
     *
     * @throws JsonProcessingException if JSON serialization fails
     */
    @Test
    void filter_whenObjectMapperThrowsException_shouldReturnInternalServerError() throws JsonProcessingException {
        when(objectMapper.writeValueAsBytes(any())).thenThrow(new JsonProcessingException("Test Exception") {});

        webTestClient.get().uri("/test")
                .exchange()
                .expectStatus().is5xxServerError();
    }
}
