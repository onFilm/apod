package com.onfilm.apodbackend.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the JWT-based {@link CookieAuthFilter}.
 */
@ExtendWith(MockitoExtension.class)
class CookieAuthFilterTest {

    private WebTestClient webTestClient;

    @Mock
    private JwtService jwtService;

    @Mock
    private ObjectMapper objectMapper;

    /**
     * Test controller simulating protected and allowlisted endpoints.
     */
    @RestController
    @CrossOrigin(origins = "http://example.com")
    static class TestController {
        @GetMapping("/test")
        public Mono<String> testEndpoint() {
            return Mono.just("success");
        }

        @PostMapping("/api/v1/auth/login")
        public Mono<String> loginEndpoint() {
            return Mono.just("login");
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
        CookieAuthFilter filter = new CookieAuthFilter(objectMapper, jwtService);
        webTestClient = WebTestClient.bindToController(new TestController())
                .webFilter(filter)
                .build();
    }

    /**
     * Tests that requests with a valid JWT cookie pass through.
     */
    @Test
    void filter_whenValidJwtCookie_shouldAllowRequest() {
        when(jwtService.parseUserId("valid-jwt")).thenReturn(Optional.of(UUID.randomUUID()));

        webTestClient.get().uri("/test")
                .cookie("access_token", "valid-jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("success");
    }

    /**
     * Tests that requests without an access_token cookie return 401.
     *
     * @throws JsonProcessingException if JSON serialization fails
     */
    @Test
    void filter_whenNoCookie_shouldReturnUnauthorized() throws JsonProcessingException {
        when(objectMapper.writeValueAsBytes(any())).thenReturn(
                "{\"error\":\"Unauthorized\",\"message\":\"A valid access_token cookie is required to access this endpoint.\"}".getBytes());

        webTestClient.get().uri("/test")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.error").isEqualTo("Unauthorized");
    }

    /**
     * Tests that requests with an invalid JWT cookie return 401.
     *
     * @throws JsonProcessingException if JSON serialization fails
     */
    @Test
    void filter_whenInvalidJwtCookie_shouldReturnUnauthorized() throws JsonProcessingException {
        when(jwtService.parseUserId("bad-jwt")).thenReturn(Optional.empty());
        when(objectMapper.writeValueAsBytes(any())).thenReturn("{\"error\":\"Unauthorized\"}".getBytes());

        webTestClient.get().uri("/test")
                .cookie("access_token", "bad-jwt")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * Tests that auth login endpoint is accessible without a cookie.
     */
    @Test
    void filter_whenAuthLoginEndpoint_shouldAllowWithoutCookie() {
        webTestClient.post().uri("/api/v1/auth/login")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("login");
    }

    /**
     * Tests that actuator health endpoint is accessible without a cookie.
     */
    @Test
    void filter_whenHealthEndpoint_shouldAllowWithoutCookie() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }

    /**
     * Tests that Swagger UI prefix is accessible without a cookie.
     */
    @Test
    void filter_whenSwaggerPrefix_shouldAllowWithoutCookie() {
        webTestClient.get().uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus().isOk();
    }

    /**
     * Tests that OPTIONS preflight requests pass through without a cookie.
     */
    @Test
    void filter_whenOptionsRequest_shouldAllowWithoutCookie() {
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
    void filter_whenObjectMapperFails_shouldReturnInternalServerError() throws JsonProcessingException {
        when(objectMapper.writeValueAsBytes(any())).thenThrow(new JsonProcessingException("Boom") {});

        webTestClient.get().uri("/test")
                .exchange()
                .expectStatus().is5xxServerError();
    }
}
