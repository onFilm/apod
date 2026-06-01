# APOD Agent — Full-Stack Streaming Integration Plan

## Overview

Transform the current Streamlit-only APOD agent into a production-ready, streaming AI assistant that serves responses through **Spring Boot → Python Agent → LLM**, delivering a ChatGPT-style typing experience in the **Angular** frontend.

> [!NOTE]
> The existing Streamlit app (`app.py`) remains untouched and continues to work as a standalone testing tool.

---

## Architecture

```mermaid
sequenceDiagram
    participant Angular as Angular UI
    participant SpringBoot as Spring Boot API
    participant Agent as Python Agent (FastAPI)
    participant Ollama as Ollama LLM
    participant APOD_API as APOD Backend API

    Angular->>SpringBoot: POST /api/v1/agent/chat (query + history)
    Note over SpringBoot: Forwards session-id cookie
    SpringBoot->>Agent: POST /chat (SSE) + Cookie: session-id=xyz
    Agent->>APOD_API: GET /apod or /apods (Cookie: session-id=xyz)
    Note over Agent: Uses session-id from request cookie,<br/>NOT self-authenticated
    APOD_API-->>Agent: Raw APOD data
    Agent->>Ollama: Parse intent → fetch data → beautify
    loop SSE token stream
        Ollama-->>Agent: token chunk
        Agent-->>SpringBoot: SSE event: {token}
        SpringBoot-->>Angular: SSE event: {token}
    end
    Agent-->>SpringBoot: SSE event: [DONE]
    SpringBoot-->>Angular: SSE event: [DONE]
```

### Data Flow Summary

| Step | Component | Action |
|------|-----------|--------|
| 1 | **Angular** | User types a query → sends POST with `{ query, history[] }` |
| 2 | **Spring Boot** | Proxies request + **forwards its session-id cookie** to the Python agent via `WebClient` |
| 3 | **Python Agent** | Extracts `session-id` from the incoming cookie → uses it for APOD API calls (no self-auth) |
| 4 | **Python Agent** | Uses LLM to parse intent → calls APOD API with session cookie → feeds data to LLM |
| 5 | **Python Agent** | Streams beautified LLM tokens back as **Server-Sent Events (SSE)** |
| 6 | **Spring Boot** | Relays the SSE stream to Angular as `text/event-stream` |
| 7 | **Angular** | Consumes SSE, renders tokens in real-time with typing animation |

> [!NOTE]
> **Session-id flow**: `app.py` (Streamlit) self-authenticates using `api_session.py`. The FastAPI server (`server.py`) does **NOT** self-authenticate — it receives the `session-id` cookie forwarded from Spring Boot and passes it through to APOD API calls.

---

## Part 1: Changes in This Repo (apod-agent)

### Goal
Add a **FastAPI server** alongside the existing Streamlit app. This server exposes a `/chat` endpoint that streams beautified LLM responses as SSE.

---

### Step 1.1 — Add Dependencies

#### [MODIFY] [requirements.txt](file:///c:/Users/prajw/git/apod-agent/requirements.txt)

Add FastAPI, Uvicorn for the HTTP server, and `sse-starlette` for SSE support:

```diff
 langchain==0.3.0
 langchain-community==0.3.0
 langchain-ollama==0.2.0
 requests==2.32.3
 python-dotenv==1.0.1
 streamlit==1.36.0
 pandas==2.2.2
+fastapi==0.115.0
+uvicorn[standard]==0.30.0
+sse-starlette==2.1.0
+colorlog==6.8.2
```

---

### Step 1.2 — Add Streaming Capability to the Agent

#### [MODIFY] [agent.py](file:///c:/Users/prajw/git/apod-agent/src/agent.py)

The agent's constructor now accepts an **optional** `session` parameter. When called from `app.py`, it self-authenticates. When called from `server.py`, it receives a pre-built session with the forwarded cookie.

Add a new method `query_stream()` that:
1. Reuses the existing intent-parsing logic (non-streaming LLM call to get structured JSON)
2. Calls the APOD API to fetch data (same as today)
3. Feeds the raw data into a **second LLM call** that generates a beautified, markdown-formatted response
4. **Streams** the response token-by-token using `ChatOllama.stream()`

```python
import logging

logger = logging.getLogger("apod_agent")

# New beautification prompt added to agent.py
BEAUTIFY_PROMPT = """You are a knowledgeable astronomy assistant. 
Given the following APOD (Astronomy Picture of the Day) data, create a beautifully 
formatted response in markdown. Include:

- An engaging introduction
- For each result: title, date, a rewritten explanation in your own words, and the image URL as a markdown image
- Interesting astronomical context or fun facts when relevant
- Use emojis sparingly for visual appeal (🌌 🔭 ⭐ 🪐)

Keep the tone conversational and educational, like a friendly astronomer explaining things.

APOD Data:
{apod_data}

User's original question: {user_query}
"""

class APODAgent:
    def __init__(self, session=None):
        self.history = []
        self.last_results = None
        self.last_search_params = None
        # If no session provided, self-authenticate (Streamlit/CLI path)
        # If session provided, use it as-is (FastAPI path — session-id from Spring Boot)
        self.session = session if session else get_authenticated_session()
        logger.info("APODAgent initialized (session=%s)", "provided" if session else "self-auth")

def query_stream(self, user_query: str, history: list[dict] = None):
    """Generator that yields beautified response tokens as SSE events."""
    logger.info("[STREAM] query_stream called — query=%r, history_len=%d", user_query, len(history or []))
    
    # Step 1: Parse intent (non-streaming, reuse existing chain)
    messages_history = self._build_history(history or [])
    structured = chain.invoke({"user_query": user_query, "history": messages_history})
    logger.info("[STREAM] LLM parsed intent — %s", structured)
    
    # Step 2: Handle clarification
    if structured.get("intent") == "clarification_needed":
        logger.info("[STREAM] Clarification needed, returning question")
        yield {"event": "clarification", "data": structured.get("clarification_question")}
        return
    
    # Step 3: Call APOD API (same as existing logic)
    logger.info("[STREAM] Fetching APOD data — endpoint=%s, params=%s", structured.get("endpoint"), structured.get("params"))
    data = self._fetch_apod_data(structured)
    logger.info("[STREAM] APOD API returned %d bytes", len(str(data)))
    
    # Step 4: Stream beautified response
    logger.info("[STREAM] Starting LLM beautification stream...")
    beautify_llm = ChatOllama(model="llama3.1", temperature=0.7, streaming=True)
    prompt = BEAUTIFY_PROMPT.format(apod_data=json.dumps(data), user_query=user_query)
    
    token_count = 0
    for chunk in beautify_llm.stream(prompt):
        token_count += 1
        yield {"event": "token", "data": chunk.content}
    
    logger.info("[STREAM] Beautification complete — %d tokens streamed", token_count)
    yield {"event": "done", "data": "[DONE]"}
```

> [!IMPORTANT]
> The existing `query()` method and CLI/Streamlit flow remain **completely unchanged**. `query_stream()` is a new parallel path. `app.py` continues to call `APODAgent()` with no arguments (self-authenticates).

---

### Step 1.3 — Create the FastAPI Server

#### [NEW] [server.py](file:///c:/Users/prajw/git/apod-agent/src/server.py)

This is the HTTP server that Spring Boot will call. It extracts the `session-id` cookie from the incoming request (forwarded by Spring Boot) and creates a `requests.Session` with that cookie — **no self-authentication**.

```python
# src/server.py
import json
import logging
import time
import requests as http_requests
from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from sse_starlette.sse import EventSourceResponse
from agent import APODAgent

# ── Logging Setup ──────────────────────────────────────────
# Configure root logger with colored output for dev
try:
    import colorlog
    handler = colorlog.StreamHandler()
    handler.setFormatter(colorlog.ColoredFormatter(
        "%(log_color)s%(asctime)s [%(levelname)s] %(name)s: %(message)s",
        datefmt="%H:%M:%S",
        log_colors={"DEBUG": "cyan", "INFO": "green", "WARNING": "yellow", "ERROR": "red"}
    ))
except ImportError:
    handler = logging.StreamHandler()
    handler.setFormatter(logging.Formatter(
        "%(asctime)s [%(levelname)s] %(name)s: %(message)s", datefmt="%H:%M:%S"
    ))

logging.basicConfig(level=logging.DEBUG, handlers=[handler])
logger = logging.getLogger("apod_server")

# ── FastAPI App ────────────────────────────────────────────
app = FastAPI(title="APOD Agent API")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

class ChatRequest(BaseModel):
    query: str
    history: list[dict] = []  # [{"role": "user", "content": "..."}, ...]

def _build_session_from_cookie(session_id: str) -> http_requests.Session:
    """Build a requests.Session using the session-id forwarded from Spring Boot."""
    session = http_requests.Session()
    session.headers.update({'Cookie': f'session-id={session_id}'})
    return session

@app.post("/chat")
async def chat(chat_request: ChatRequest, request: Request):
    """SSE streaming endpoint for chat responses.
    Expects session-id cookie forwarded from Spring Boot."""
    
    # Extract session-id from the cookie forwarded by Spring Boot
    session_id = request.cookies.get("session-id")
    logger.info("── POST /chat ──────────────────────────────────")
    logger.info("  session-id : %s", session_id or "<MISSING>")
    logger.info("  query      : %r", chat_request.query)
    logger.info("  history    : %d messages", len(chat_request.history))
    logger.debug("  cookies    : %s", dict(request.cookies))
    
    if not session_id:
        logger.error("  ✗ Rejected — missing session-id cookie")
        return {"error": "Missing session-id cookie"}, 401
    
    # Build a session with the forwarded cookie (no self-auth)
    session = _build_session_from_cookie(session_id)
    agent = APODAgent(session=session)
    start_time = time.time()
    
    async def event_generator():
        event_count = 0
        try:
            for event in agent.query_stream(chat_request.query, chat_request.history):
                event_count += 1
                logger.debug("  → SSE #%d  event=%s  len=%d", event_count, event["event"], len(event["data"]))
                yield {
                    "event": event["event"],
                    "data": json.dumps({"content": event["data"]})
                }
        except Exception as e:
            logger.error("  ✗ Stream error: %s", e, exc_info=True)
            yield {"event": "error", "data": json.dumps({"content": str(e)})}
        finally:
            elapsed = time.time() - start_time
            logger.info("  ✓ Stream complete — %d events in %.2fs", event_count, elapsed)
    
    return EventSourceResponse(event_generator())

@app.get("/health")
async def health():
    logger.debug("Health check")
    return {"status": "ok"}
```

**Run with:** `uvicorn server:app --host 0.0.0.0 --port 8000`

---

### Step 1.4 — Refactor Agent for Reuse

#### [MODIFY] [agent.py](file:///c:/Users/prajw/git/apod-agent/src/agent.py)

Extract shared logic into private methods so both `query()` and `query_stream()` can reuse them:

```python
def _build_history(self, history: list[dict]) -> list:
    """Convert dict history to LangChain message objects."""
    messages = []
    for msg in history[-10:]:
        if msg["role"] == "user":
            messages.append(HumanMessage(content=msg["content"]))
        else:
            messages.append(AIMessage(content=msg["content"]))
    return messages

def _fetch_apod_data(self, structured: dict) -> Any:
    """Fetch data from APOD API based on parsed intent."""
    endpoint = structured.get("endpoint")
    params = structured.get("params", {})
    
    if endpoint == "apod":
        return self.call_apod_single(params.get("date"))
    else:
        return self.call_apods_list(params)
```

---

## Part 2: Changes in Spring Boot

See the standalone guide: [springboot-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/springboot-integration.md)

**Summary**: Add a `WebClient`-based SSE proxy that forwards the `session-id` cookie from Angular to the Python agent and relays the token stream back.

| File | Action | Description |
|------|--------|-------------|
| `pom.xml` | MODIFY | Add `spring-boot-starter-webflux` |
| `application.properties` | MODIFY | Add `agent.base-url=http://localhost:8000` |
| `AgentChatRequest.java` | NEW | DTO for chat request (query + history) |
| `AgentStreamEvent.java` | NEW | DTO for stream event (content) |
| `AgentService.java` | NEW | WebClient service to proxy SSE stream |
| `AgentController.java` | NEW | REST controller: `POST /api/v1/agent/chat` |

---

## Part 3: Changes in Angular Frontend

See the standalone guide: [angular-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/angular-integration.md)

**Summary**: Build a ChatGPT-style chat component using native `fetch` + `ReadableStream` for SSE consumption, with markdown rendering and a typing cursor animation.

| File | Action | Description |
|------|--------|-------------|
| `package.json` | MODIFY | Add `ngx-markdown`, `marked` |
| `agent-chat.service.ts` | NEW | SSE streaming service using native `fetch` |
| `agent-chat.component.ts` | NEW | Chat component with streaming state management |
| `agent-chat.component.html` | NEW | ChatGPT-style template with markdown + cursor |
| `agent-chat.component.scss` | NEW | Modern chat UI styling |

---

### Step 2.1 — Add WebFlux Dependency

#### [MODIFY] `pom.xml` (or `build.gradle`)

```xml
<!-- For reactive WebClient to consume SSE streams -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

> [!WARNING]
> If your Spring Boot app uses `spring-boot-starter-web` (servlet-based), adding `spring-boot-starter-webflux` alongside it will give you access to `WebClient` without switching the entire app to reactive mode. The app will still run on Tomcat.

---

### Step 2.2 — Create the DTOs

#### [NEW] `AgentChatRequest.java`

```java
public class AgentChatRequest {
    private String query;
    private List<ChatMessage> history;
    
    // getters, setters, constructors
    
    public static class ChatMessage {
        private String role;    // "user" or "assistant"
        private String content;
        // getters, setters
    }
}
```

#### [NEW] `AgentStreamEvent.java`

```java
public class AgentStreamEvent {
    private String content;
    // getter, setter
}
```

---

### Step 2.3 — Create the Agent Proxy Service

#### [NEW] `AgentService.java`

The service forwards the **session-id cookie** from the incoming HTTP request to the Python agent.

```java
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

### Step 2.4 — Create the REST Controller

#### [NEW] `AgentController.java`

```java
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

### Step 2.5 — Add Configuration

#### [MODIFY] `application.properties` (or `application.yml`)

```properties
# Python APOD Agent server URL
agent.base-url=http://localhost:8000
```

---

## Part 3: Changes in Angular Frontend

### Goal
Build a **ChatGPT-style chat component** that sends queries to Spring Boot and renders the streaming response with a typing animation.

---

### Step 3.1 — Create the Agent Chat Service

#### [NEW] `agent-chat.service.ts`

```typescript
import { environment } from '../../environments/environment';

@Injectable({ providedIn: 'root' })
export class AgentChatService {
  
  private baseUrl = '/api/v1/agent';
  private debug = !environment.production; // enable console logs in dev
  
  streamChat(query: string, history: ChatMessage[]): Observable<AgentStreamEvent> {
    return new Observable(observer => {
      const abortController = new AbortController();
      const startTime = performance.now();
      let tokenCount = 0;
      
      if (this.debug) console.log('[AgentChat] → POST /chat', { query, historyLength: history.length });
      
      fetch(`${this.baseUrl}/chat`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ query, history }),
        signal: abortController.signal,
      }).then(response => {
        if (this.debug) console.log('[AgentChat] ← Response status:', response.status);
        
        if (!response.ok) {
          console.error('[AgentChat] ✗ HTTP error:', response.status, response.statusText);
          observer.error(new Error(`HTTP ${response.status}: ${response.statusText}`));
          return;
        }
        
        const reader = response.body!.getReader();
        const decoder = new TextDecoder();
        let buffer = '';
        
        const read = () => {
          reader.read().then(({ done, value }) => {
            if (done) {
              if (this.debug) {
                const elapsed = ((performance.now() - startTime) / 1000).toFixed(2);
                console.log(`[AgentChat] ✓ Stream complete — ${tokenCount} tokens in ${elapsed}s`);
              }
              observer.complete();
              return;
            }
            
            buffer += decoder.decode(value, { stream: true });
            const lines = buffer.split('\n');
            buffer = lines.pop() || '';
            
            for (const line of lines) {
              if (line.startsWith('data:')) {
                const data = line.slice(5).trim();
                if (data === '[DONE]') {
                  observer.complete();
                  return;
                }
                try {
                  const parsed = JSON.parse(data);
                  tokenCount++;
                  observer.next(parsed);
                } catch (e) {
                  if (this.debug) console.warn('[AgentChat] Skipping malformed SSE:', line);
                }
              }
            }
            read();
          });
        };
        read();
      }).catch(err => {
        console.error('[AgentChat] ✗ Fetch error:', err);
        observer.error(err);
      });
      
      return () => {
        if (this.debug) console.log('[AgentChat] Stream aborted by consumer');
        abortController.abort();
      };
    });
  }
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
}

export interface AgentStreamEvent {
  content: string;
}
```

> [!TIP]
> We use the native `fetch` API with `ReadableStream` instead of Angular's `HttpClient` because `HttpClient` does not natively support SSE streaming for POST requests. This gives us fine-grained control over chunk processing.

---

### Step 3.2 — Create the Chat Component

#### [NEW] `agent-chat.component.ts`

```typescript
@Component({
  selector: 'app-agent-chat',
  templateUrl: './agent-chat.component.html',
  styleUrls: ['./agent-chat.component.scss']
})
export class AgentChatComponent {
  messages: ChatMessage[] = [];
  currentQuery = '';
  isStreaming = false;
  streamingContent = '';
  
  constructor(private agentChat: AgentChatService) {}
  
  sendMessage() {
    if (!this.currentQuery.trim() || this.isStreaming) return;
    
    const query = this.currentQuery;
    this.currentQuery = '';
    
    // Add user message
    this.messages.push({ role: 'user', content: query });
    
    // Start streaming
    this.isStreaming = true;
    this.streamingContent = '';
    
    this.agentChat.streamChat(query, this.messages).subscribe({
      next: (event) => {
        this.streamingContent += event.content;
      },
      complete: () => {
        this.messages.push({ role: 'assistant', content: this.streamingContent });
        this.streamingContent = '';
        this.isStreaming = false;
      },
      error: (err) => {
        this.messages.push({ role: 'assistant', content: '❌ Error: Could not get response.' });
        this.isStreaming = false;
      }
    });
  }
}
```

---

### Step 3.3 — Create the Chat Template

#### [NEW] `agent-chat.component.html`

Key features for the ChatGPT-style UI:
- **Markdown rendering**: Use a library like `ngx-markdown` or `marked` to render the streamed markdown
- **Typing cursor**: A blinking cursor (`▌`) at the end of the streaming content
- **Auto-scroll**: Chat container auto-scrolls to the latest message
- **Message bubbles**: Distinct styling for user vs assistant messages

```html
<div class="chat-container">
  <div class="chat-messages" #chatMessages>
    
    <div *ngFor="let msg of messages" 
         class="message" 
         [ngClass]="msg.role">
      <div class="avatar">{{ msg.role === 'user' ? '👤' : '🌌' }}</div>
      <div class="content" [innerHTML]="msg.content | markdown"></div>
    </div>
    
    <!-- Streaming message (assistant is typing) -->
    <div *ngIf="isStreaming" class="message assistant streaming">
      <div class="avatar">🌌</div>
      <div class="content">
        <span [innerHTML]="streamingContent | markdown"></span>
        <span class="cursor">▌</span>
      </div>
    </div>
    
  </div>
  
  <div class="chat-input">
    <input [(ngModel)]="currentQuery"
           (keydown.enter)="sendMessage()"
           placeholder="Ask about APOD pictures..."
           [disabled]="isStreaming" />
    <button (click)="sendMessage()" [disabled]="isStreaming || !currentQuery.trim()">
      Send
    </button>
  </div>
</div>
```

---

### Step 3.4 — Add Markdown Rendering

Install a markdown library to render the LLM's beautified output:

```bash
npm install ngx-markdown marked
```

Create a `MarkdownPipe` or use `ngx-markdown`'s built-in pipe to convert the streamed markdown content into rendered HTML in real-time.

---

### Step 3.5 — Styling (ChatGPT-style)

#### [NEW] `agent-chat.component.scss`

```scss
.chat-container {
  display: flex;
  flex-direction: column;
  height: 100vh;
  max-width: 800px;
  margin: 0 auto;
  background: #f7f7f8;
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 24px;
}

.message {
  display: flex;
  gap: 16px;
  padding: 24px 0;
  border-bottom: 1px solid #e5e5e5;
  
  &.user {
    background: white;
  }
  
  &.assistant {
    background: #f7f7f8;
  }
  
  .avatar {
    font-size: 24px;
    flex-shrink: 0;
  }
  
  .content {
    flex: 1;
    line-height: 1.6;
    font-size: 15px;
    color: #374151;
    
    // Markdown content styling
    h1, h2, h3 { margin: 12px 0 8px; }
    p { margin: 8px 0; }
    img { max-width: 100%; border-radius: 8px; margin: 12px 0; }
    code { background: #f3f4f6; padding: 2px 6px; border-radius: 4px; }
  }
}

// Blinking cursor animation
.cursor {
  animation: blink 1s step-end infinite;
  color: #10a37f;
  font-weight: bold;
}

@keyframes blink {
  50% { opacity: 0; }
}

.chat-input {
  display: flex;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e5e5e5;
  background: white;
  
  input {
    flex: 1;
    padding: 12px 16px;
    border: 1px solid #d1d5db;
    border-radius: 8px;
    font-size: 15px;
    outline: none;
    
    &:focus {
      border-color: #10a37f;
      box-shadow: 0 0 0 2px rgba(16, 163, 127, 0.1);
    }
  }
  
  button {
    padding: 12px 24px;
    background: #10a37f;
    color: white;
    border: none;
    border-radius: 8px;
    cursor: pointer;
    font-weight: 600;
    
    &:disabled {
      opacity: 0.5;
      cursor: not-allowed;
    }
  }
}
```

---

## Summary of All File Changes

### This Repo (apod-agent)

| File | Action | Description |
|------|--------|-------------|
| [requirements.txt](file:///c:/Users/prajw/git/apod-agent/requirements.txt) | MODIFY | Add `fastapi`, `uvicorn`, `sse-starlette`, `colorlog` |
| [agent.py](file:///c:/Users/prajw/git/apod-agent/src/agent.py) | MODIFY | Add `query_stream()`, `_build_history()`, `_fetch_apod_data()`, beautification prompt, logging |
| `src/server.py` | NEW | FastAPI server with `/chat` SSE endpoint, `/health`, structured logging |

### Other Repos (see standalone docs)

| Guide | Location |
|-------|----------|
| Spring Boot | [docs/springboot-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/springboot-integration.md) |
| Angular | [docs/angular-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/angular-integration.md) |

---

## Startup Order

```
1. Ollama          → ollama serve (model: llama3.1)
2. Spring Boot     → mvn spring-boot:run (port 8080) — serves APOD data API
3. Python Agent    → uvicorn src.server:app --port 8000 --log-level debug — AI agent with SSE
4. Angular         → ng serve (port 4200) — frontend UI
```

---

## Logging & Debug Strategy

All three layers use structured, leveled logging to make debugging the full request lifecycle easy.

### Python Agent (agent.py + server.py)

Uses Python's built-in `logging` module with optional `colorlog` for colored terminal output.

| Logger Name | Where | What It Logs |
|-------------|-------|-------------|
| `apod_server` | `server.py` | Request received, session-id extraction, SSE event count, stream duration, errors |
| `apod_agent` | `agent.py` | Intent parsing results, APOD API calls + params, token count, stream lifecycle |

**Log levels**:
- `DEBUG` — Individual SSE tokens, raw cookies, full structured output from LLM
- `INFO` — Request lifecycle: received → intent parsed → API called → stream started → stream complete
- `ERROR` — Missing cookies, API failures, LLM errors (with stack trace)

**Sample console output**:
```
17:23:01 [INFO] apod_server: ── POST /chat ──────────────────────────────────
17:23:01 [INFO] apod_server:   session-id : abc123-def456
17:23:01 [INFO] apod_server:   query      : 'show 5 recent nebula pictures'
17:23:01 [INFO] apod_server:   history    : 2 messages
17:23:01 [INFO] apod_agent:  APODAgent initialized (session=provided)
17:23:01 [INFO] apod_agent:  [STREAM] query_stream called — query='show 5 recent nebula pictures', history_len=2
17:23:02 [INFO] apod_agent:  [STREAM] LLM parsed intent — {'endpoint': 'apods', 'params': {'q': 'nebula', '_size': 5}, 'intent': 'search'}
17:23:02 [INFO] apod_agent:  [STREAM] Fetching APOD data — endpoint=apods, params={'q': 'nebula', '_size': 5}
17:23:03 [INFO] apod_agent:  [STREAM] APOD API returned 4821 bytes
17:23:03 [INFO] apod_agent:  [STREAM] Starting LLM beautification stream...
17:23:03 [DEBUG] apod_server:   → SSE #1  event=token  len=2
17:23:03 [DEBUG] apod_server:   → SSE #2  event=token  len=4
  ... (tokens omitted) ...
17:23:08 [INFO] apod_agent:  [STREAM] Beautification complete — 247 tokens streamed
17:23:08 [INFO] apod_server:   ✓ Stream complete — 248 events in 5.12s
```

> [!TIP]
> Run uvicorn with `--log-level debug` to also see Uvicorn's own request logs. Set `--log-level warning` in production to suppress token-level debug output.

For **Spring Boot** and **Angular** logging details, see their respective standalone guides.

---

## Open Questions

> [!IMPORTANT]
> **Session management**: The current design creates a new `APODAgent` per request using the forwarded session-id. Conversation history is passed in each request payload. For multi-user support with server-side memory, should we maintain a dict of agents keyed by session-id?

> [!IMPORTANT]
> **LLM model choice**: The beautification step uses a second LLM call with `temperature=0.7` for creative writing. Should this use the same `llama3.1` model, or would you prefer a different/larger model for better prose quality?

---

## Sample Payloads

### Python Agent `/chat` Endpoint

**Request**: `POST http://localhost:8000/chat`

```
Headers:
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

**First request (no history)**:

```json
{
  "query": "Show me today's APOD",
  "history": []
}
```

**Response**: `text/event-stream` (SSE)

```
event: token
data: {"content": "🌌 Here are 5 stunning nebula images..."}

event: token
data: {"content": "## 1. The Crab Nebula"}

event: done
data: {"content": "[DONE]"}
```

**Clarification response**:

```
event: clarification
data: {"content": "Could you clarify — are you looking for a specific date or recent pictures?"}

event: done
data: {"content": "[DONE]"}
```

**Error (missing cookie)**:

```json
{"error": "Missing session-id cookie"}
```
`HTTP 401 Unauthorized`

> [!NOTE]
> For Spring Boot and Angular sample payloads, see:
> - [docs/springboot-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/springboot-integration.md)
> - [docs/angular-integration.md](file:///c:/Users/prajw/git/apod-agent/docs/angular-integration.md)

---

## Verification Plan

### Automated Tests
1. **Python Agent**: `pytest` test for `query_stream()` — mock the LLM and APOD API, verify SSE events are yielded correctly
2. **Spring Boot**: Integration test for `AgentController` — use `WebTestClient` to verify SSE stream relay
3. **End-to-end**: `curl` test to verify the full pipeline:
   ```bash
   curl -N -X POST http://localhost:8000/chat \
     -H "Content-Type: application/json" \
     -d '{"query": "show 5 recent APODs", "history": []}'
   ```

### Manual Verification
1. Start all 4 services in order
2. Open Angular app → type a query → verify tokens stream in real-time
3. Verify markdown renders correctly (images, headers, bold text)
4. Verify conversation history works across multiple messages
5. Verify the existing Streamlit app still works independently
