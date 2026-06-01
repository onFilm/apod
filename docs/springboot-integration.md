# Spring Boot — APOD Agent Integration Guide

This document describes all changes needed in the **Spring Boot** application to proxy chat requests to the Python APOD Agent and relay the streaming response back to the Angular frontend.

---

## Architecture (Spring Boot's Role)

```mermaid
sequenceDiagram
    participant Angular as Angular UI
    participant SpringBoot as Spring Boot API
    participant Agent as Python Agent (FastAPI :8000)

    Angular->>SpringBoot: POST /api/v1/agent/chat + Cookie: session-id=xyz
    Note over SpringBoot: Extracts session-id cookie
    SpringBoot->>Agent: POST /chat (SSE) + Cookie: session-id=xyz
    loop SSE token stream
        Agent-->>SpringBoot: SSE event: {token}
        SpringBoot-->>Angular: SSE event: {token}
    end
    Agent-->>SpringBoot: SSE event: [DONE]
    SpringBoot-->>Angular: SSE event: [DONE]
```

Spring Boot acts as a **transparent SSE proxy** — it:
1. Receives the chat request + session cookie from Angular
2. Forwards both to the Python agent via reactive `WebClient`
3. Relays the SSE token stream back to Angular as `text/event-stream`

---

## Step 1 — Add WebFlux Dependency

### `pom.xml`

```xml
<!-- For reactive WebClient to consume SSE streams -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

> **Note**: If your app uses `spring-boot-starter-web` (servlet-based), adding `spring-boot-starter-webflux` alongside it gives you access to `WebClient` without switching the entire app to reactive mode. The app will still run on Tomcat.

---

## Step 2 — Create the DTOs

### `AgentChatRequest.java`

```java
package com.yourpackage.agent.dto;

import java.util.List;

public class AgentChatRequest {
    private String query;
    private List<ChatMessage> history;

    // --- Constructors ---
    public AgentChatRequest() {}

    public AgentChatRequest(String query, List<ChatMessage> history) {
        this.query = query;
        this.history = history;
    }

    // --- Getters / Setters ---
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public List<ChatMessage> getHistory() { return history; }
    public void setHistory(List<ChatMessage> history) { this.history = history; }

    // --- Nested DTO ---
    public static class ChatMessage {
        private String role;    // "user" or "assistant"
        private String content;

        public ChatMessage() {}

        public ChatMessage(String role, String content) {
            this.role = role;
            this.content = content;
        }

        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }
}
```

### `AgentStreamEvent.java`

```java
package com.yourpackage.agent.dto;

public class AgentStreamEvent {
    private String content;

    public AgentStreamEvent() {}

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
```

---

## Step 3 — Create the Agent Proxy Service

### `AgentService.java`

```java
package com.yourpackage.agent.service;

import com.yourpackage.agent.dto.AgentChatRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);
    private final WebClient webClient;

    public AgentService(@Value("${agent.base-url:http://localhost:8000}") String agentBaseUrl) {
        this.webClient = WebClient.builder()
                .baseUrl(agentBaseUrl)
                .build();
        log.info("AgentService initialized — target: {}", agentBaseUrl);
    }

    /**
     * Stream chat response from Python agent.
     * Forwards the session-id cookie from the original request.
     */
    public Flux<ServerSentEvent<String>> streamChat(AgentChatRequest request, String sessionId) {
        log.info("[AGENT] Proxying chat → query='{}', history={} msgs, session-id={}",
                 request.getQuery(), request.getHistory().size(), sessionId);

        return webClient.post()
                .uri("/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("session-id", sessionId)   // Forward session cookie
                .bodyValue(request)
                .retrieve()
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {})
                .doOnNext(sse -> log.debug("[AGENT] ← SSE event={} len={}", sse.event(),
                                           sse.data() != null ? sse.data().length() : 0))
                .doOnComplete(() -> log.info("[AGENT] Stream complete"))
                .doOnError(e -> log.error("[AGENT] Stream error: {}", e.getMessage(), e))
                .map(sse -> ServerSentEvent.<String>builder()
                        .event(sse.event())
                        .data(sse.data())
                        .build());
    }
}
```

---

## Step 4 — Create the REST Controller

### `AgentController.java`

```java
package com.yourpackage.agent.controller;

import com.yourpackage.agent.dto.AgentChatRequest;
import com.yourpackage.agent.service.AgentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    private static final Logger log = LoggerFactory.getLogger(AgentController.class);
    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(
            @RequestBody AgentChatRequest request,
            @CookieValue("session-id") String sessionId) {
        log.info("[CHAT] POST /api/v1/agent/chat — session-id={}, query='{}'", sessionId, request.getQuery());
        return agentService.streamChat(request, sessionId);
    }
}
```

---

## Step 5 — Add Configuration

### `application.properties`

```properties
# Python APOD Agent server URL
agent.base-url=http://localhost:8000

# Agent proxy debug logging (set to INFO in production)
logging.level.com.yourpackage.agent=DEBUG
```

---

## Logging

Uses SLF4J with Logback (default Spring Boot logger).

| Class | What It Logs |
|-------|-------------|
| `AgentController` | Incoming request: session-id, query text |
| `AgentService` | Outgoing proxy call: query, history size, cookie. Each SSE event received (DEBUG). Stream complete/error |

**Sample log output**:
```
INFO  AgentController : [CHAT] POST /api/v1/agent/chat — session-id=abc123, query='show 5 recent nebula pictures'
INFO  AgentService    : [AGENT] Proxying chat → query='show 5 recent nebula pictures', history=2 msgs, session-id=abc123
DEBUG AgentService    : [AGENT] ← SSE event=token len=2
DEBUG AgentService    : [AGENT] ← SSE event=token len=4
  ...
INFO  AgentService    : [AGENT] Stream complete
```

---

## Sample Payloads

### Request from Angular

```
POST /api/v1/agent/chat HTTP/1.1
Host: localhost:8080
Content-Type: application/json
Cookie: session-id=abc123-def456-ghi789
```

```json
{
  "query": "Show me 5 recent pictures of nebulae",
  "history": [
    {
      "role": "user",
      "content": "What is APOD?"
    },
    {
      "role": "assistant",
      "content": "APOD stands for Astronomy Picture of the Day..."
    }
  ]
}
```

### First Request (no history)

```json
{
  "query": "Show me today's APOD",
  "history": []
}
```

### Proxied Request to Python Agent

```
POST http://localhost:8000/chat HTTP/1.1
Content-Type: application/json
Cookie: session-id=abc123-def456-ghi789
```

(Same JSON body as above)

### SSE Response (relayed to Angular)

```
event: token
data: {"content": "🌌 "}

event: token
data: {"content": "Here"}

event: token
data: {"content": " are"}

event: token
data: {"content": " 5"}

event: token
data: {"content": " stunning nebula images..."}

event: token
data: {"content": "## 1. The Crab Nebula"}

event: done
data: {"content": "[DONE]"}
```

### Clarification Response

```
event: clarification
data: {"content": "Could you clarify — are you looking for a specific date or recent pictures?"}

event: done
data: {"content": "[DONE]"}
```

---

## File Checklist

| File | Action | Package |
|------|--------|---------|
| `pom.xml` | MODIFY | — |
| `application.properties` | MODIFY | — |
| `AgentChatRequest.java` | NEW | `com.yourpackage.agent.dto` |
| `AgentStreamEvent.java` | NEW | `com.yourpackage.agent.dto` |
| `AgentService.java` | NEW | `com.yourpackage.agent.service` |
| `AgentController.java` | NEW | `com.yourpackage.agent.controller` |
