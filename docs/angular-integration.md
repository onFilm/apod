# Angular — APOD Agent Chat UI Guide

This document describes all changes needed in the **Angular** application to build a ChatGPT-style streaming chat interface that communicates with the Spring Boot backend.

---

## Architecture (Angular's Role)

```mermaid
sequenceDiagram
    participant User as User
    participant Angular as Angular Chat Component
    participant SpringBoot as Spring Boot API (:8080)

    User->>Angular: Types query, clicks Send
    Angular->>SpringBoot: POST /api/v1/agent/chat (query + history)
    Note over Angular: Cookie: session-id sent automatically
    loop SSE token stream
        SpringBoot-->>Angular: SSE event: {token}
        Angular->>Angular: Append token to streaming content
        Angular->>User: Render markdown + blinking cursor ▌
    end
    SpringBoot-->>Angular: SSE event: [DONE]
    Angular->>User: Final rendered message (cursor removed)
```

Angular:
1. Sends user query + conversation history as a POST request
2. Consumes the SSE stream using native `fetch` + `ReadableStream`
3. Renders tokens in real-time with markdown formatting and a typing cursor

---

## Step 1 — Install Dependencies

```bash
npm install ngx-markdown marked
```

- **ngx-markdown**: Provides a `MarkdownPipe` and `MarkdownComponent` for rendering LLM markdown output
- **marked**: The underlying markdown parser

---

## Step 2 — Create the Chat Service

### `agent-chat.service.ts`

Uses the native `fetch` API with `ReadableStream` instead of Angular's `HttpClient`, because `HttpClient` does not natively support SSE streaming for POST requests.

```typescript
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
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

---

## Step 3 — Create the Chat Component

### `agent-chat.component.ts`

```typescript
import { Component, ViewChild, ElementRef, AfterViewChecked } from '@angular/core';
import { AgentChatService, ChatMessage } from './agent-chat.service';

@Component({
  selector: 'app-agent-chat',
  templateUrl: './agent-chat.component.html',
  styleUrls: ['./agent-chat.component.scss']
})
export class AgentChatComponent implements AfterViewChecked {
  messages: ChatMessage[] = [];
  currentQuery = '';
  isStreaming = false;
  streamingContent = '';

  @ViewChild('chatMessages') private chatMessagesRef!: ElementRef;

  constructor(private agentChat: AgentChatService) {}

  ngAfterViewChecked() {
    this.scrollToBottom();
  }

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

  clearChat() {
    this.messages = [];
    this.streamingContent = '';
  }

  private scrollToBottom() {
    try {
      this.chatMessagesRef.nativeElement.scrollTop =
        this.chatMessagesRef.nativeElement.scrollHeight;
    } catch (err) {}
  }
}
```

---

## Step 4 — Create the Chat Template

### `agent-chat.component.html`

```html
<div class="chat-container">
  <!-- Header -->
  <div class="chat-header">
    <h2>🌌 APOD Assistant</h2>
    <button class="clear-btn" (click)="clearChat()" *ngIf="messages.length">
      🗑️ Clear
    </button>
  </div>

  <!-- Messages -->
  <div class="chat-messages" #chatMessages>

    <!-- Welcome message when empty -->
    <div *ngIf="!messages.length" class="welcome">
      <div class="welcome-icon">🔭</div>
      <h3>Ask me about Astronomy Pictures of the Day</h3>
      <p>Try: "Show me 5 recent APODs", "Search for milky way", or "APOD on 15-03-2024"</p>
    </div>

    <!-- Chat messages -->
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

  <!-- Input -->
  <div class="chat-input">
    <input [(ngModel)]="currentQuery"
           (keydown.enter)="sendMessage()"
           placeholder="Ask about APOD pictures..."
           [disabled]="isStreaming" />
    <button (click)="sendMessage()"
            [disabled]="isStreaming || !currentQuery.trim()"
            class="send-btn">
      <span *ngIf="!isStreaming">Send</span>
      <span *ngIf="isStreaming" class="loading-dots">●●●</span>
    </button>
  </div>
</div>
```

---

## Step 5 — Styling (ChatGPT-style)

### `agent-chat.component.scss`

```scss
// ── Layout ──────────────────────────────────────────────
.chat-container {
  display: flex;
  flex-direction: column;
  height: 100vh;
  max-width: 800px;
  margin: 0 auto;
  background: #f7f7f8;
  font-family: 'Inter', 'Segoe UI', sans-serif;
}

// ── Header ──────────────────────────────────────────────
.chat-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  border-bottom: 1px solid #e5e5e5;
  background: white;

  h2 {
    margin: 0;
    font-size: 18px;
    font-weight: 600;
  }

  .clear-btn {
    background: none;
    border: 1px solid #d1d5db;
    border-radius: 6px;
    padding: 6px 12px;
    cursor: pointer;
    font-size: 13px;
    color: #6b7280;

    &:hover {
      background: #f3f4f6;
    }
  }
}

// ── Messages Area ───────────────────────────────────────
.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 24px;
}

.welcome {
  text-align: center;
  padding: 80px 24px;
  color: #6b7280;

  .welcome-icon {
    font-size: 48px;
    margin-bottom: 16px;
  }

  h3 {
    font-size: 20px;
    color: #374151;
    margin-bottom: 8px;
  }

  p {
    font-size: 14px;
    max-width: 400px;
    margin: 0 auto;
    line-height: 1.5;
  }
}

// ── Message Bubbles ─────────────────────────────────────
.message {
  display: flex;
  gap: 16px;
  padding: 24px 0;
  border-bottom: 1px solid #e5e5e5;

  &.user {
    .content {
      background: white;
      border-radius: 12px;
      padding: 12px 16px;
      box-shadow: 0 1px 2px rgba(0, 0, 0, 0.05);
    }
  }

  &.assistant {
    background: transparent;
  }

  .avatar {
    font-size: 24px;
    flex-shrink: 0;
    width: 32px;
    height: 32px;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  .content {
    flex: 1;
    line-height: 1.7;
    font-size: 15px;
    color: #374151;

    // ── Markdown content styling ──
    h1, h2, h3 {
      margin: 16px 0 8px;
      color: #111827;
    }

    h1 { font-size: 22px; }
    h2 { font-size: 18px; }
    h3 { font-size: 16px; }

    p { margin: 8px 0; }

    img {
      max-width: 100%;
      border-radius: 8px;
      margin: 12px 0;
      box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1);
    }

    code {
      background: #f3f4f6;
      padding: 2px 6px;
      border-radius: 4px;
      font-size: 13px;
    }

    pre {
      background: #1e1e1e;
      color: #d4d4d4;
      padding: 16px;
      border-radius: 8px;
      overflow-x: auto;

      code {
        background: none;
        padding: 0;
        color: inherit;
      }
    }

    strong { color: #111827; }

    ul, ol {
      padding-left: 24px;
      margin: 8px 0;
    }

    li { margin: 4px 0; }
  }
}

// ── Typing Cursor ───────────────────────────────────────
.cursor {
  animation: blink 1s step-end infinite;
  color: #10a37f;
  font-weight: bold;
  font-size: 18px;
}

@keyframes blink {
  50% { opacity: 0; }
}

// ── Input Area ──────────────────────────────────────────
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
    font-family: inherit;

    &:focus {
      border-color: #10a37f;
      box-shadow: 0 0 0 2px rgba(16, 163, 127, 0.15);
    }

    &:disabled {
      background: #f9fafb;
    }
  }

  .send-btn {
    padding: 12px 24px;
    background: #10a37f;
    color: white;
    border: none;
    border-radius: 8px;
    cursor: pointer;
    font-weight: 600;
    font-size: 14px;
    font-family: inherit;
    min-width: 80px;
    transition: background 0.2s;

    &:hover:not(:disabled) {
      background: #0d8a6a;
    }

    &:disabled {
      opacity: 0.5;
      cursor: not-allowed;
    }
  }
}

// ── Loading Dots ────────────────────────────────────────
.loading-dots {
  animation: pulse 1.5s ease-in-out infinite;
  font-size: 12px;
  letter-spacing: 2px;
}

@keyframes pulse {
  0%, 100% { opacity: 0.3; }
  50% { opacity: 1; }
}
```

---

## Step 6 — Module Setup

Make sure these are imported in your module:

```typescript
// app.module.ts (or feature module)
import { FormsModule } from '@angular/forms';
import { MarkdownModule } from 'ngx-markdown';

@NgModule({
  imports: [
    FormsModule,
    MarkdownModule.forRoot(),
    // ...
  ],
  declarations: [
    AgentChatComponent,
    // ...
  ]
})
export class AppModule {}
```

If using standalone components (Angular 17+):

```typescript
// agent-chat.component.ts
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, MarkdownModule],
  // ...
})
```

---

## Logging

Uses browser `console` methods, automatically disabled in production builds.

| Level | What It Logs |
|-------|-------------|
| `console.log` | Request sent (query + history length), response status, stream completion (token count + elapsed time) |
| `console.warn` | Malformed SSE events skipped |
| `console.error` | HTTP errors, fetch failures |

**Sample browser console output** (DevTools → Console):

```
[AgentChat] → POST /chat {query: "show 5 recent nebula pictures", historyLength: 2}
[AgentChat] ← Response status: 200
[AgentChat] ✓ Stream complete — 247 tokens in 5.14s
```

---

## Sample Payloads

### Request to Spring Boot

```
POST /api/v1/agent/chat HTTP/1.1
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

### SSE Response (consumed by service)

```
event: token
data: {"content": "🌌 Here are 5 stunning nebula images..."}

event: token
data: {"content": "## 1. The Crab Nebula\n*Date: 28-05-2026*"}

event: done
data: {"content": "[DONE]"}
```

### Clarification Response

```
event: clarification
data: {"content": "Could you clarify — are you looking for a specific date or recent pictures?"}
```

---

## File Checklist

| File | Action | Description |
|------|--------|-------------|
| `package.json` | MODIFY | Add `ngx-markdown`, `marked` |
| `agent-chat.service.ts` | NEW | SSE streaming service using native `fetch` |
| `agent-chat.component.ts` | NEW | Chat component with streaming state management |
| `agent-chat.component.html` | NEW | ChatGPT-style template with markdown + typing cursor |
| `agent-chat.component.scss` | NEW | Modern chat UI styling |
| `app.module.ts` | MODIFY | Import `FormsModule`, `MarkdownModule` |
