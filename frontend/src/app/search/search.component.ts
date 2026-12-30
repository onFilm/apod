import { Component, EventEmitter, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { environment } from '../../environments/environment';

@Component({
  selector: 'app-search',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './search.component.html',
  styleUrl: './search.component.css'
})
export class SearchComponent {
  @Output() search = new EventEmitter<string>();

  readonly agentChatEnabled = environment.features.agentChat;
  mode: 'search' | 'ai' = 'search';
  searchTerm = '';

  constructor(private router: Router) {}

  setMode(mode: 'search' | 'ai') {
    this.mode = mode;
  }

  captureText(event: Event) {
    const input = event.target as HTMLInputElement;
    this.searchTerm = input.value;
  }

  searchQuery() {
    const trimmed = this.searchTerm.trim();
    if (this.mode === 'ai' && this.agentChatEnabled && trimmed) {
      this.router.navigate(['/ask'], { queryParams: { q: trimmed } });
      return;
    }
    this.search.emit(this.searchTerm);
  }
}
