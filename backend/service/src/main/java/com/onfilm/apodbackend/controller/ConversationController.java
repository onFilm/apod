package com.onfilm.apodbackend.controller;

import com.onfilm.apodbackend.dto.ConversationDetailDto;
import com.onfilm.apodbackend.dto.ConversationSummaryDto;
import com.onfilm.apodbackend.dto.ConversationTitleRequest;
import com.onfilm.apodbackend.filter.CookieAuthFilter;
import com.onfilm.apodbackend.service.ConversationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/**
 * REST controller exposing per-user conversation management endpoints.
 */
@RestController
@RequestMapping("/api/v1/conversations")
@RequiredArgsConstructor
@Tag(name = "Conversations", description = "Per-user AI conversation CRUD endpoints")
public class ConversationController {

    private final ConversationService conversationService;

    /**
     * Lists conversations owned by the authenticated user.
     *
     * @param exchange Current web exchange.
     * @return List of conversation summaries.
     */
    @Operation(summary = "List user conversations")
    @GetMapping
    public Mono<List<ConversationSummaryDto>> list(ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        return Mono.just(conversationService.list(userId));
    }

    /**
     * Creates a new conversation for the authenticated user.
     *
     * @param request  Optional initial title.
     * @param exchange Current web exchange.
     * @return Created conversation summary.
     */
    @Operation(summary = "Create a new conversation")
    @PostMapping
    public Mono<ResponseEntity<ConversationSummaryDto>> create(
            @RequestBody(required = false) ConversationTitleRequest request,
            ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        String title = request != null ? request.getTitle() : null;
        return Mono.just(ResponseEntity.status(HttpStatus.CREATED)
                .body(conversationService.create(userId, title)));
    }

    /**
     * Retrieves a single conversation and its messages.
     *
     * @param id       Conversation ID.
     * @param exchange Current web exchange.
     * @return Conversation detail payload.
     */
    @Operation(summary = "Get conversation with messages")
    @GetMapping("/{id}")
    public Mono<ConversationDetailDto> get(@PathVariable UUID id, ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        return Mono.just(conversationService.get(userId, id));
    }

    /**
     * Renames an existing conversation.
     *
     * @param id       Conversation ID.
     * @param request  New title payload.
     * @param exchange Current web exchange.
     * @return Updated conversation summary.
     */
    @Operation(summary = "Rename a conversation")
    @PatchMapping("/{id}")
    public Mono<ConversationSummaryDto> rename(
            @PathVariable UUID id,
            @RequestBody ConversationTitleRequest request,
            ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        return Mono.just(conversationService.rename(userId, id, request.getTitle()));
    }

    /**
     * Deletes a conversation and its messages.
     *
     * @param id       Conversation ID.
     * @param exchange Current web exchange.
     * @return HTTP 204 No Content.
     */
    @Operation(summary = "Delete a conversation")
    @DeleteMapping("/{id}")
    public Mono<ResponseEntity<Void>> delete(@PathVariable UUID id, ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        conversationService.delete(userId, id);
        return Mono.just(ResponseEntity.noContent().build());
    }
}
