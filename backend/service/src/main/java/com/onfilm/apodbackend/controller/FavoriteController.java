package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.model.UserFavorite;
import com.onfilm.apodbackend.repository.UserFavoriteRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * REST controller managing per-user liked APOD dates in PostgreSQL.
 */
@RestController
@RequestMapping("/api/v1/favorites")
@RequiredArgsConstructor
@Tag(name = "Favorites", description = "Per-user liked APOD endpoints")
public class FavoriteController {

    private final UserFavoriteRepository favoriteRepository;

    /**
     * Lists all liked APOD dates for the authenticated user.
     *
     * @param exchange Current web exchange.
     * @return List of liked ISO dates, newest first.
     */
    @Operation(summary = "List liked APOD dates for current user")
    @GetMapping
    public Mono<List<LocalDate>> listFavorites(ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        List<LocalDate> dates = favoriteRepository.findByUserIdOrderByApodDateDesc(userId).stream()
                .map(UserFavorite::getApodDate)
                .toList();
        return Mono.just(dates);
    }

    /**
     * Adds an APOD date to the current user's favorites.
     *
     * @param date     ISO APOD date.
     * @param exchange Current web exchange.
     * @return HTTP 204 No Content.
     */
    @Operation(summary = "Like an APOD date")
    @PostMapping("/{date}")
    public Mono<ResponseEntity<Void>> addFavorite(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        favoriteRepository.save(new UserFavorite(userId, date, Instant.now()));
        return Mono.just(ResponseEntity.noContent().build());
    }

    /**
     * Removes an APOD date from the current user's favorites.
     *
     * @param date     ISO APOD date.
     * @param exchange Current web exchange.
     * @return HTTP 204 No Content.
     */
    @Operation(summary = "Unlike an APOD date")
    @DeleteMapping("/{date}")
    @Transactional
    public Mono<ResponseEntity<Void>> removeFavorite(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        favoriteRepository.deleteByUserIdAndApodDate(userId, date);
        return Mono.just(ResponseEntity.noContent().build());
    }
}
