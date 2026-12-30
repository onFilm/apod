package com.onfilm.apodbackend.service;

import com.onfilm.apodbackend.dto.AgentPlanDto;
import com.onfilm.apodbackend.dto.ApodResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * HTTP client communicating with the stateless Python FastAPI agent service.
 */
@Service
public class AgentClient {

    private final WebClient webClient;

    /**
     * Constructs a new {@link AgentClient}.
     *
     * @param builder      Shared Spring {@link WebClient.Builder}.
     * @param agentBaseUrl Base URL for the FastAPI agent container (e.g. {@code http://agent:8000}).
     */
    public AgentClient(
            WebClient.Builder builder,
            @Value("${app.agent.base-url:http://agent:8000}") String agentBaseUrl) {
        this.webClient = builder.baseUrl(agentBaseUrl).build();
    }

    /**
     * Calls {@code POST /plan} to translate a prompt into a structured backend query plan.
     *
     * @param query   User prompt.
     * @param history Recent conversation history ({@code role}, {@code content}).
     * @return Planned routing decision.
     */
    public Mono<AgentPlanDto> plan(String query, List<Map<String, String>> history) {
        return webClient.post()
                .uri("/plan")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("query", query, "history", history))
                .retrieve()
                .bodyToMono(AgentPlanDto.class);
    }

    /**
     * Streams SSE events from {@code POST /summarize/stream}.
     *
     * @param query   User prompt.
     * @param history Recent conversation history.
     * @param results Matched APOD records retrieved directly from PostgreSQL.
     * @return Flux of SSE events ({@code results}, {@code delta}, {@code done}).
     */
    public Flux<ServerSentEvent<String>> streamSummary(
            String query,
            List<Map<String, String>> history,
            List<ApodResponse> results) {
        return webClient.post()
                .uri("/summarize/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(Map.of("query", query, "history", history, "results", results))
                .retrieve()
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
    }
}
