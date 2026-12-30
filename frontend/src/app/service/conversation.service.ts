import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface ConversationSummary {
  id: string;
  title: string;
  createdAt: string;
  updatedAt: string;
}

export interface AskApodCard {
  date: string;
  title: string;
  explanation?: string;
  url: string;
  hdurl?: string;
  media_type: string;
  commentary?: string;
}

export interface ConversationMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  apodCards?: AskApodCard[] | null;
  createdAt: string;
}

export interface ConversationDetail extends ConversationSummary {
  messages: ConversationMessage[];
}

export interface StreamCallbacks {
  onTitle?: (title: string) => void;
  onResults?: (cards: AskApodCard[]) => void;
  onDelta?: (text: string) => void;
  onDone?: (summary: string) => void;
  onError?: (message: string) => void;
}

@Injectable({
  providedIn: 'root'
})
export class ConversationService {
  private readonly baseUrl = `${environment.apiUrl}/api/v1/conversations`;

  constructor(private http: HttpClient) {}

  list(): Observable<ConversationSummary[]> {
    return this.http.get<ConversationSummary[]>(this.baseUrl);
  }

  create(title?: string): Observable<ConversationSummary> {
    return this.http.post<ConversationSummary>(this.baseUrl, title ? { title } : {});
  }

  get(id: string): Observable<ConversationDetail> {
    return this.http.get<ConversationDetail>(`${this.baseUrl}/${id}`);
  }

  rename(id: string, title: string): Observable<ConversationSummary> {
    return this.http.patch<ConversationSummary>(`${this.baseUrl}/${id}`, { title });
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${id}`);
  }

  async streamMessage(id: string, content: string, callbacks: StreamCallbacks): Promise<void> {
    const response = await fetch(`${this.baseUrl}/${id}/messages`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream'
      },
      body: JSON.stringify({ content })
    });

    if (!response.ok || !response.body) {
      callbacks.onError?.(`Request failed (HTTP ${response.status}).`);
      return;
    }

    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';

    while (true) {
      const { value, done } = await reader.read();
      if (done) {
        break;
      }
      buffer += decoder.decode(value, { stream: true });
      const blocks = buffer.split('\n\n');
      buffer = blocks.pop() || '';

      for (const block of blocks) {
        let eventName = 'message';
        const dataLines: string[] = [];
        for (const line of block.split('\n')) {
          if (line.startsWith('event:')) {
            eventName = line.slice(6).trim();
          } else if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).trim());
          }
        }
        if (dataLines.length === 0) {
          continue;
        }
        try {
          const payload = JSON.parse(dataLines.join('\n'));
          if (eventName === 'title' && payload.title) {
            callbacks.onTitle?.(payload.title);
          } else if (eventName === 'results' && Array.isArray(payload.cards)) {
            callbacks.onResults?.(payload.cards);
          } else if (eventName === 'delta' && typeof payload.text === 'string') {
            callbacks.onDelta?.(payload.text);
          } else if (eventName === 'done') {
            callbacks.onDone?.(payload.summary || '');
          }
        } catch {
          // Ignore malformed keep-alive or partial chunk
        }
      }
    }
  }
}
