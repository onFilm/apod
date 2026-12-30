package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.config.JacksonConfig;
import com.onfilm.apodbackend.dto.ConversationDetailDto;
import com.onfilm.apodbackend.dto.ConversationSummaryDto;
import com.onfilm.apodbackend.dto.ConversationTitleRequest;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.service.ConversationService;
import com.onfilm.apodbackend.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ConversationController}.
 */
@WebFluxTest(ConversationController.class)
@Import({CookieAuthFilter.class, JacksonConfig.class})
class ConversationControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private ConversationService conversationService;

    @MockBean
    private JwtService jwtService;

    /**
     * Tests list, create, get, rename, and delete endpoints.
     */
    @Test
    void conversationsEndpoints_withValidJwt_shouldSucceed() {
        UUID userId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        Instant now = Instant.now();
        ConversationSummaryDto summary = new ConversationSummaryDto(convId, "Stars", now, now);
        ConversationDetailDto detail = new ConversationDetailDto(convId, "Stars", now, now, List.of());

        when(jwtService.parseUserId("jwt")).thenReturn(Optional.of(userId));
        when(conversationService.list(userId)).thenReturn(List.of(summary));
        when(conversationService.create(userId, "Stars")).thenReturn(summary);
        when(conversationService.get(userId, convId)).thenReturn(detail);
        when(conversationService.rename(userId, convId, "Nebulae"))
                .thenReturn(new ConversationSummaryDto(convId, "Nebulae", now, now));

        webTestClient.get().uri("/api/v1/conversations")
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[0].title").isEqualTo("Stars");

        webTestClient.post().uri("/api/v1/conversations")
                .cookie("access_token", "jwt")
                .bodyValue(new ConversationTitleRequest("Stars"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.id").isEqualTo(convId.toString());

        webTestClient.get().uri("/api/v1/conversations/" + convId)
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.title").isEqualTo("Stars");

        webTestClient.patch().uri("/api/v1/conversations/" + convId)
                .cookie("access_token", "jwt")
                .bodyValue(new ConversationTitleRequest("Nebulae"))
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.title").isEqualTo("Nebulae");

        webTestClient.delete().uri("/api/v1/conversations/" + convId)
                .cookie("access_token", "jwt")
                .exchange()
                .expectStatus().isNoContent();
        verify(conversationService).delete(userId, convId);
    }
}
