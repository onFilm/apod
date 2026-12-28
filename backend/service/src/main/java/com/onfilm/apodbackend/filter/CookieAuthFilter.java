package com.onfilm.apodbackend.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.service.SessionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * Web filter that validates the {@code session-id} cookie on protected routes while
 * allowing public auth, health check, and OpenAPI/Swagger endpoints.
 */
@Component
@Slf4j
@Order(1)
public class CookieAuthFilter implements WebFilter {

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/authenticate",
            "/actuator/health",
            "/actuator/info",
            "/swagger-ui.html",
            "/v3/api-docs"
    );

    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/actuator/health/",
            "/swagger-ui/",
            "/v3/api-docs/",
            "/webjars/"
    );

    private final ObjectMapper objectMapper;
    private final SessionService sessionService;

    /**
     * Constructs a new {@code CookieAuthFilter}.
     *
     * @param objectMapper   The {@link ObjectMapper} used for JSON error responses.
     * @param sessionService The {@link SessionService} used to validate sessions.
     */
    public CookieAuthFilter(ObjectMapper objectMapper, SessionService sessionService) {
        this.objectMapper = objectMapper;
        this.sessionService = sessionService;
    }

    /**
     * Intercepts requests and enforces cookie-based authentication on non-public routes.
     *
     * @param exchange The current {@link ServerWebExchange}.
     * @param chain    The {@link WebFilterChain}.
     * @return A {@link Mono} completing when filter processing finishes.
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        log.debug("CookieAuthFilter: Intercepting request for {}", path);

        if (request.getMethod() == HttpMethod.OPTIONS || isPublicPath(path)) {
            return chain.filter(exchange);
        }

        HttpCookie sessionCookie = request.getCookies().getFirst("session-id");
        if (sessionCookie != null && sessionService.isValidSession(sessionCookie.getValue())) {
            return chain.filter(exchange);
        }

        log.warn("CookieAuthFilter: No valid session-id cookie found for {}. Rejecting request.", path);
        return writeErrorResponse(exchange.getResponse());
    }

    /**
     * Checks whether the requested path is publicly accessible without a session cookie.
     *
     * @param path Request URI path.
     * @return {@code true} if the path is allowlisted, otherwise {@code false}.
     */
    private boolean isPublicPath(String path) {
        if (PUBLIC_PATHS.contains(path)) {
            return true;
        }
        return PUBLIC_PREFIXES.stream().anyMatch(path::startsWith);
    }

    /**
     * Writes an HTTP 401 JSON error response.
     *
     * @param response The HTTP response.
     * @return A {@link Mono} completing once the response body is written.
     */
    private Mono<Void> writeErrorResponse(ServerHttpResponse response) {
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        Map<String, String> errorDetails = Map.of(
                "error", "Unauthorized",
                "message", "A valid session-id cookie is required to access this endpoint."
        );

        try {
            byte[] bytes = objectMapper.writeValueAsBytes(errorDetails);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (JsonProcessingException e) {
            log.error("Error writing JSON error response", e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR);
            return response.setComplete();
        }
    }
}
