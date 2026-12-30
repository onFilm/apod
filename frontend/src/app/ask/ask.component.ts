import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { HeaderComponent } from '../header/header.component';
import {
  ConversationDetail,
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
  error = '';

  editingId: string | null = null;
  editingTitle = '';
  prompt = '';
  notice = '';

  constructor(private conversationService: ConversationService) {}

  ngOnInit() {
    this.loadList();
  }

  loadList(selectId?: string) {
    this.loadingList = true;
    this.error = '';
    this.conversationService.list().subscribe({
      next: items => {
        this.conversations = items;
        this.loadingList = false;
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
        this.notice = '';
      },
      error: () => {
        this.error = 'Could not create a new conversation.';
      }
    });
  }

  selectConversation(id: string) {
    this.loadingDetail = true;
    this.error = '';
    this.notice = '';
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
    if (!this.prompt.trim()) {
      return;
    }
    this.notice = 'Live AI streaming replies are arriving in Milestone 3 — conversation CRUD is active now!';
  }
}
