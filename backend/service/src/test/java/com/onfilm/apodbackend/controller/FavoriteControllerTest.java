package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.config.JacksonConfig;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.model.UserFavorite;
import com.onfilm.apodbackend.repository.UserFavoriteRepository;
import com.onfilm.apodbackend.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FavoriteController}.
 */
@WebFluxTest(FavoriteController.class)
@Import({CookieAuthFilter.class, JacksonConfig.class})
class FavoriteControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private UserFavoriteRepository favoriteRepository;

    @MockBean
    private JwtService jwtService;

    /**
     * Tests listing, adding, and deleting favorites for the authenticated user.
     */
    @Test
    void favoritesCrud_withValidCookie_shouldSucceed() {
        UUID userId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 29);
        when(jwtService.parseUserId("jwt")).thenReturn(Optional.of(userId));
        when(favoriteRepository.findByUserIdOrderByApodDateDesc(userId))
                .thenReturn(List.of(new UserFavorite(userId, date, Instant.now())));

        webTestClient.get().uri("/api/v1/favorites")
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0]").isEqualTo("2026-12-29");

        webTestClient.post().uri("/api/v1/favorites/2026-12-29")
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isNoContent();
        verify(favoriteRepository).save(any(UserFavorite.class));

        webTestClient.delete().uri("/api/v1/favorites/2026-12-29")
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isNoContent();
        verify(favoriteRepository).deleteByUserIdAndApodDate(userId, date);
    }
}
