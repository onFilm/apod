package com.onfilm.apodbackend.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.service.JwtService;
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
import java.util.Optional;
import java.util.UUID;

/**
 * Web filter validating the {@code access_token} HttpOnly JWT cookie on protected routes
 * while allowlisting auth, actuator health, and OpenAPI/Swagger routes.
 */
@Component
@Slf4j
@Order(1)
public class CookieAuthFilter implements WebFilter {

    /** Cookie name carrying the signed JWT access token. */
    public static final String ACCESS_TOKEN_COOKIE = "access_token";

    /** Exchange attribute storing the authenticated {@link UUID} user ID. */
    public static final String USER_ID_ATTR = "authenticatedUserId";

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/auth/signup",
            "/api/v1/auth/login",
            "/api/v1/auth/logout",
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
    private final JwtService jwtService;

    /**
     * Constructs a new {@code CookieAuthFilter}.
     *
     * @param objectMapper The {@link ObjectMapper} used for JSON error responses.
     * @param jwtService   The {@link JwtService} used to verify JWT access tokens.
     */
    public CookieAuthFilter(ObjectMapper objectMapper, JwtService jwtService) {
        this.objectMapper = objectMapper;
        this.jwtService = jwtService;
    }

    /**
     * Intercepts requests and enforces JWT cookie authentication on non-public routes.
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

        HttpCookie cookie = request.getCookies().getFirst(ACCESS_TOKEN_COOKIE);
        if (cookie != null) {
            Optional<UUID> userId = jwtService.parseUserId(cookie.getValue());
            if (userId.isPresent()) {
                exchange.getAttributes().put(USER_ID_ATTR, userId.get());
                return chain.filter(exchange);
            }
        }

        log.warn("CookieAuthFilter: Missing or invalid access_token cookie for {}.", path);
        return writeErrorResponse(exchange.getResponse());
    }

    /**
     * Checks whether the requested path is publicly accessible without authentication.
     *
     * @param path Request URI path.
     * @return {@code true} if the path is allowlisted.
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
     * @return A {@link Mono} completing once written.
     */
    private Mono<Void> writeErrorResponse(ServerHttpResponse response) {
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        Map<String, String> errorDetails = Map.of(
                "error", "Unauthorized",
                "message", "A valid access_token cookie is required to access this endpoint."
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
