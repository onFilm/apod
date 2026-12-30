package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.dto.AuthRequest;
import com.onfilm.apodbackend.dto.AuthResponse;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.model.UserAccount;
import com.onfilm.apodbackend.service.AuthService;
import com.onfilm.apodbackend.service.JwtService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * REST controller managing user signup, login, logout, and current-user lookup via HttpOnly JWT cookies.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Email/password authentication endpoints issuing HttpOnly JWT cookies")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;

    @Value("${app.cookie.secure:true}")
    private boolean cookieSecure = true;

    /**
     * Registers a new user and issues an HttpOnly JWT cookie.
     *
     * @param request Signup credentials.
     * @return Created user profile.
     */
    @Operation(summary = "Register a new account")
    @PostMapping("/signup")
    public Mono<ResponseEntity<AuthResponse>> signup(@RequestBody AuthRequest request) {
        UserAccount user = authService.signup(request.getEmail(), request.getPassword());
        ResponseCookie cookie = buildAuthCookie(jwtService.generateToken(user.getId(), user.getEmail()), jwtService.getExpirationSeconds());
        return Mono.just(ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AuthResponse(user.getId(), user.getEmail())));
    }

    /**
     * Authenticates an existing user and issues an HttpOnly JWT cookie.
     *
     * @param request Login credentials.
     * @return Authenticated user profile.
     */
    @Operation(summary = "Sign in with email and password")
    @PostMapping("/login")
    public Mono<ResponseEntity<AuthResponse>> login(@RequestBody AuthRequest request) {
        UserAccount user = authService.login(request.getEmail(), request.getPassword());
        ResponseCookie cookie = buildAuthCookie(jwtService.generateToken(user.getId(), user.getEmail()), jwtService.getExpirationSeconds());
        return Mono.just(ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AuthResponse(user.getId(), user.getEmail())));
    }

    /**
     * Clears the JWT cookie.
     *
     * @return Empty 204 response with expired cookie.
     */
    @Operation(summary = "Sign out and clear auth cookie")
    @PostMapping("/logout")
    public Mono<ResponseEntity<Void>> logout() {
        ResponseCookie cleared = buildAuthCookie("", 0);
        return Mono.just(ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build());
    }

    /**
     * Returns the currently authenticated user profile.
     *
     * @param exchange Current web exchange carrying {@link CookieAuthFilter#USER_ID_ATTR}.
     * @return Current user profile.
     */
    @Operation(summary = "Get current authenticated user")
    @GetMapping("/me")
    public Mono<AuthResponse> me(ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        UserAccount user = authService.getUser(userId);
        return Mono.just(new AuthResponse(user.getId(), user.getEmail()));
    }

    /**
     * Builds the HttpOnly JWT cookie.
     *
     * @param value  Cookie token value.
     * @param maxAge Cookie max-age in seconds.
     * @return Configured {@link ResponseCookie}.
     */
    private ResponseCookie buildAuthCookie(String value, long maxAge) {
        return ResponseCookie.from(CookieAuthFilter.ACCESS_TOKEN_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
