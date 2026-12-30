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
}
