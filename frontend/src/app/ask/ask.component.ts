import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { HeaderComponent } from '../header/header.component';
import {
  ConversationDetail,
  ConversationMessage,
  ConversationService,
  ConversationSummary
} from '../service/conversation.service';

@Component({
  selector: 'app-ask',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, HeaderComponent],
  templateUrl: './ask.component.html',
  styleUrl: './ask.component.css'
})
export class AskComponent implements OnInit {
  conversations: ConversationSummary[] = [];
  active: ConversationDetail | null = null;
  loadingList = true;
  loadingDetail = false;
  streaming = false;
  error = '';

  editingId: string | null = null;
  editingTitle = '';
  prompt = '';

  private pendingInitialQuery = '';

  constructor(
    private conversationService: ConversationService,
    private route: ActivatedRoute,
    private router: Router
  ) {}

  ngOnInit() {
    const q = (this.route.snapshot.queryParamMap.get('q') || '').trim();
    if (q) {
      this.pendingInitialQuery = q;
      this.router.navigate([], { queryParams: {}, replaceUrl: true });
    }
    this.loadList();
  }

  loadList(selectId?: string) {
    this.loadingList = true;
    this.error = '';
    this.conversationService.list().subscribe({
      next: items => {
        this.conversations = items;
        this.loadingList = false;

        if (this.pendingInitialQuery) {
          const initial = this.pendingInitialQuery;
          this.pendingInitialQuery = '';
          this.createAndSend(initial);
          return;
        }

        const targetId = selectId || (this.active ? this.active.id : items[0]?.id);
        if (targetId && items.some(item => item.id === targetId)) {
          this.selectConversation(targetId);
        } else {
          this.active = null;
        }
      },
      error: () => {
        this.loadingList = false;
        this.error = 'Failed to load conversations.';
      }
    });
  }

  newConversation() {
    this.error = '';
    this.conversationService.create().subscribe({
      next: created => {
        this.conversations = [created, ...this.conversations];
        this.active = { ...created, messages: [] };
      },
      error: () => {
        this.error = 'Could not create a new conversation.';
      }
    });
  }

  selectConversation(id: string) {
    if (this.streaming) {
      return;
    }
    this.loadingDetail = true;
    this.error = '';
    this.conversationService.get(id).subscribe({
      next: detail => {
        this.active = detail;
        this.loadingDetail = false;
      },
      error: () => {
        this.loadingDetail = false;
        this.error = 'Failed to load conversation messages.';
      }
    });
  }

  startRename(item: ConversationSummary, event: Event) {
    event.stopPropagation();
    this.editingId = item.id;
    this.editingTitle = item.title;
  }

  cancelRename(event?: Event) {
    event?.stopPropagation();
    this.editingId = null;
    this.editingTitle = '';
  }

  saveRename(item: ConversationSummary, event?: Event) {
    event?.stopPropagation();
    const trimmed = this.editingTitle.trim();
    if (!trimmed) {
      return;
    }
    this.conversationService.rename(item.id, trimmed).subscribe({
      next: updated => {
        this.conversations = this.conversations.map(c => (c.id === updated.id ? updated : c));
        if (this.active?.id === updated.id) {
          this.active = { ...this.active, title: updated.title, updatedAt: updated.updatedAt };
        }
        this.cancelRename();
      },
      error: () => {
        this.error = 'Could not rename conversation.';
      }
    });
  }

  deleteConversation(item: ConversationSummary, event: Event) {
    event.stopPropagation();
    if (!window.confirm(`Delete "${item.title}"?`)) {
      return;
    }
    this.conversationService.delete(item.id).subscribe({
      next: () => {
        this.conversations = this.conversations.filter(c => c.id !== item.id);
        if (this.active?.id === item.id) {
          const next = this.conversations[0];
          if (next) {
            this.selectConversation(next.id);
          } else {
            this.active = null;
          }
        }
      },
      error: () => {
        this.error = 'Could not delete conversation.';
      }
    });
  }

  onSubmitPrompt() {
    const trimmed = this.prompt.trim();
    if (!trimmed || this.streaming) {
      return;
    }
    this.prompt = '';
    if (!this.active) {
      this.createAndSend(trimmed);
      return;
    }
    this.sendToActive(trimmed);
  }

  private createAndSend(text: string) {
    this.conversationService.create().subscribe({
      next: created => {
        this.conversations = [created, ...this.conversations];
        this.active = { ...created, messages: [] };
        this.sendToActive(text);
      },
      error: () => {
        this.error = 'Could not create conversation.';
      }
    });
  }

  private async sendToActive(text: string) {
    if (!this.active) {
      return;
    }
    const convId = this.active.id;
    const now = new Date().toISOString();
    const userMsg: ConversationMessage = {
      id: `tmp-u-${Date.now()}`,
      role: 'user',
      content: text,
      createdAt: now
    };
    const assistantMsg: ConversationMessage = {
      id: `tmp-a-${Date.now()}`,
      role: 'assistant',
      content: '',
      apodCards: [],
      createdAt: now
    };

    this.active.messages = [...this.active.messages, userMsg, assistantMsg];
    this.streaming = true;
    this.error = '';

    try {
      await this.conversationService.streamMessage(convId, text, {
        onTitle: title => {
          if (this.active?.id === convId) {
            this.active.title = title;
          }
          this.conversations = this.conversations.map(c =>
            c.id === convId ? { ...c, title, updatedAt: new Date().toISOString() } : c
          );
        },
        onResults: cards => {
          assistantMsg.apodCards = cards;
        },
        onDelta: chunk => {
          assistantMsg.content += chunk;
        },
        onDone: summary => {
          if (summary && !assistantMsg.content) {
            assistantMsg.content = summary;
          }
        },
        onError: message => {
          this.error = message;
        }
      });
    } catch {
      this.error = 'Streaming connection interrupted.';
    } finally {
      this.streaming = false;
    }
  }
}
