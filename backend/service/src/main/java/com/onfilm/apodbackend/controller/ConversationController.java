package com.onfilm.apodbackend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * REST controller exposing per-user conversation CRUD and SSE AI chat orchestration.
 */
@RestController
@RequestMapping("/api/v1/conversations")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Conversations", description = "Per-user AI conversation CRUD and SSE chat endpoints")
public class ConversationController {

    private final ConversationService conversationService;
    private final AgentClient agentClient;
    private final ApodService apodService;
    private final ObjectMapper objectMapper;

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

    /**
     * Sends a prompt to a conversation, orchestrating {@code agent /plan}, Postgres APOD search,
     * and {@code agent /summarize/stream} SSE streaming while persisting both turns.
     *
     * @param id       Conversation ID.
     * @param request  User prompt payload.
     * @param exchange Current web exchange.
     * @return SSE stream emitting {@code title}, {@code results}, {@code delta}, and {@code done}.
     */
    @Operation(summary = "Send a message and stream AI response via SSE")
    @PostMapping(value = "/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> ask(
            @PathVariable UUID id,
            @RequestBody AskMessageRequest request,
            ServerWebExchange exchange) {
        UUID userId = exchange.getAttribute(CookieAuthFilter.USER_ID_ATTR);
        String prompt = request != null && request.getContent() != null ? request.getContent().trim() : "";
        if (prompt.isEmpty()) {
            return Flux.error(new IllegalArgumentException("Message content must not be blank."));
        }

        Conversation conversation = conversationService.requireOwned(userId, id);
        List<Map<String, String>> history = conversationService.recentHistory(id, 10);
        conversationService.addMessage(id, "user", prompt, null);

        return agentClient.plan(prompt, history)
                .flatMapMany(plan -> handlePlan(conversation, prompt, history, plan))
                .onErrorResume(err -> {
                    log.error("AI orchestration failed for conversation {}", id, err);
                    String msg = "Sorry, the AI service is temporarily unavailable.";
                    conversationService.addMessage(id, "assistant", msg, null);
                    return Flux.just(
                            sse("results", "{\"cards\":[]}"),
                            sse("delta", toJson(Map.of("text", msg))),
                            sse("done", toJson(Map.of("summary", msg, "count", 0)))
                    );
                });
    }

    /**
     * Executes the planner decision directly against PostgreSQL and streams summarization.
     *
     * @param conversation Owned conversation entity.
     * @param prompt       User prompt text.
     * @param history      Prior turns.
     * @param plan         Structured query plan from agent.
     * @return SSE event stream.
     */
    private Flux<ServerSentEvent<String>> handlePlan(
            Conversation conversation,
            String prompt,
            List<Map<String, String>> history,
            AgentPlanDto plan) {
        conversationService.maybeAutoTitle(conversation, plan.getSuggestedTitle());
        ServerSentEvent<String> titleEvent = sse("title", toJson(Map.of("title", conversation.getTitle())));

        if ("clarification_needed".equals(plan.getIntent())) {
            String question = plan.getClarificationQuestion() != null
                    ? plan.getClarificationQuestion()
                    : "Could you clarify what astronomy picture you are looking for?";
            conversationService.addMessage(conversation.getId(), "assistant", question, null);
            return Flux.just(
                    titleEvent,
                    sse("results", "{\"cards\":[]}"),
                    sse("delta", toJson(Map.of("text", question))),
                    sse("done", toJson(Map.of("summary", question, "count", 0)))
            );
        }

        return queryApodsFromPlan(plan).collectList()
                .flatMapMany(records -> streamAndPersist(conversation.getId(), prompt, history, records, titleEvent));
    }

    /**
     * Queries APOD records directly from PostgreSQL according to the agent plan.
     *
     * @param plan Query plan from {@code agent /plan}.
     * @return Matching APOD records.
     */
    private Flux<ApodResponse> queryApodsFromPlan(AgentPlanDto plan) {
        Map<String, Object> params = plan.getParams() != null ? plan.getParams() : Map.of();
        if ("apod".equals(plan.getEndpoint()) && params.get("date") != null) {
            return apodService.getApod(LocalDate.parse(params.get("date").toString())).flux();
        }
        String query = params.get("q") != null ? params.get("q").toString().trim() : "";
        String sort = params.get("_sort") != null ? params.get("_sort").toString() : "date";
        String order = params.get("_order") != null ? params.get("_order").toString() : "desc";
        Integer offset = parseInt(params.get("_offset"), 0);
        Integer size = Math.min(12, Math.max(1, parseInt(params.get("_size"), 6)));

        if (!query.isEmpty()) {
            return apodService.searchApods(query, sort, order, offset, size);
        }
        return apodService.getApods(sort, order, offset, size);
    }

    /**
     * Proxies SSE chunks from {@code agent /summarize/stream} and persists the final assistant turn.
     *
     * @param conversationId Target conversation ID.
     * @param prompt         User prompt.
     * @param history        Recent history.
     * @param records        Matched APOD rows.
     * @param titleEvent     Initial title SSE event.
     * @return Streamed SSE events.
     */
    private Flux<ServerSentEvent<String>> streamAndPersist(
            UUID conversationId,
            String prompt,
            List<Map<String, String>> history,
            List<ApodResponse> records,
            ServerSentEvent<String> titleEvent) {
        AtomicReference<String> cardsJson = new AtomicReference<>(null);
        StringBuilder summaryBuf = new StringBuilder();
        AtomicReference<String> finalSummary = new AtomicReference<>(null);

        Flux<ServerSentEvent<String>> upstream = agentClient.streamSummary(prompt, history, records)
                .doOnNext(event -> captureEvent(event, cardsJson, summaryBuf, finalSummary))
                .doOnComplete(() -> {
                    String content = finalSummary.get() != null ? finalSummary.get() : summaryBuf.toString().trim();
                    if (!content.isEmpty() || cardsJson.get() != null) {
                        conversationService.addMessage(conversationId, "assistant", content, cardsJson.get());
                    }
                });

        return Flux.concat(Mono.just(titleEvent), upstream);
    }

    /**
     * Captures cards JSON and summary text from streamed SSE events for persistence.
     *
     * @param event        Incoming SSE event.
     * @param cardsJson    Captured JSON string for {@code apod_cards}.
     * @param summaryBuf   Accumulated delta text.
     * @param finalSummary Final summary from {@code done} event.
     */
    private void captureEvent(
            ServerSentEvent<String> event,
            AtomicReference<String> cardsJson,
            StringBuilder summaryBuf,
            AtomicReference<String> finalSummary) {
        String data = event.data();
        if (data == null || data.isBlank()) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(data);
            if ("results".equals(event.event()) && node.has("cards")) {
                cardsJson.set(objectMapper.writeValueAsString(node.get("cards")));
            } else if ("delta".equals(event.event()) && node.has("text")) {
                summaryBuf.append(node.get("text").asText());
            } else if ("done".equals(event.event()) && node.has("summary")) {
                finalSummary.set(node.get("summary").asText());
            }
        } catch (Exception ex) {
            log.warn("Could not parse SSE event payload for persistence: {}", ex.getMessage());
        }
    }

    /**
     * Parses an integer parameter with a safe fallback default.
     *
     * @param value    Raw value.
     * @param fallback Fallback integer.
     * @return Parsed integer.
     */
    private int parseInt(Object value, int fallback) {
        if (value instanceof Number num) {
            return num.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(value.toString());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /**
     * Builds a {@link ServerSentEvent}.
     *
     * @param event Event name.
     * @param data  JSON payload string.
     * @return SSE instance.
     */
    private ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    /**
     * Serializes a map to JSON safely.
     *
     * @param payload Map to serialize.
     * @return JSON string.
     */
    private String toJson(Map<String, ?> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{}";
        }
    }
}
