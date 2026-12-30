package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.config.JacksonConfig;
import com.onfilm.apodbackend.dto.AgentPlanDto;
import com.onfilm.apodbackend.dto.ApodResponse;
import com.onfilm.apodbackend.dto.AskMessageRequest;
import com.onfilm.apodbackend.dto.ConversationDetailDto;
import com.onfilm.apodbackend.dto.ConversationSummaryDto;
import com.onfilm.apodbackend.dto.ConversationTitleRequest;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.model.Conversation;
import com.onfilm.apodbackend.service.AgentClient;
import com.onfilm.apodbackend.service.ApodService;
import com.onfilm.apodbackend.service.ConversationService;
import com.onfilm.apodbackend.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
    private AgentClient agentClient;

    @MockBean
    private ApodService apodService;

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

    /**
     * Tests SSE message orchestration with mocked planner and summary stream.
     */
    @Test
    void ask_shouldStreamEventsAndPersistAssistantTurn() {
        UUID userId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        Conversation conv = new Conversation(convId, userId, "New conversation", Instant.now(), Instant.now());
        AgentPlanDto plan = new AgentPlanDto("apods", "search", Map.of("q", "uranus", "_size", 6), null, "Uranus rings");
        ApodResponse apod = new ApodResponse();
        apod.setDate(LocalDate.of(2026, 12, 29));
        apod.setTitle("The Rings and Moons of Uranus");

        when(jwtService.parseUserId("jwt")).thenReturn(Optional.of(userId));
        when(conversationService.requireOwned(userId, convId)).thenReturn(conv);
        when(conversationService.recentHistory(convId, 10)).thenReturn(List.of());
        when(agentClient.plan(eq("Uranus rings"), anyList())).thenReturn(Mono.just(plan));
        when(apodService.searchApods("uranus", "date", "desc", 0, 6)).thenReturn(Flux.just(apod));
        when(agentClient.streamSummary(anyString(), anyList(), anyList())).thenReturn(Flux.just(
                ServerSentEvent.<String>builder().event("results").data("{\"cards\":[{\"title\":\"Uranus\"}]}").build(),
                ServerSentEvent.<String>builder().event("delta").data("{\"text\":\"Summary text\"}").build(),
                ServerSentEvent.<String>builder().event("done").data("{\"summary\":\"Summary text\",\"count\":1}").build()
        ));

        webTestClient.post().uri("/api/v1/conversations/" + convId + "/messages")
                .cookie("access_token", "jwt")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new AskMessageRequest("Uranus rings"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(body -> org.junit.jupiter.api.Assertions.assertTrue(body.contains("Summary text")));

        verify(conversationService).addMessage(convId, "user", "Uranus rings", null);
        verify(conversationService).addMessage(eq(convId), eq("assistant"), eq("Summary text"), any());
    }
}
