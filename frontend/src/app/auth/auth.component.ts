import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../service/auth.service';
import { FavoritesService } from '../service/favorites.service';

@Component({
  selector: 'app-auth',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './auth.component.html',
  styleUrl: './auth.component.css'
})
export class AuthComponent {
  mode: 'login' | 'signup' = 'login';
  email = '';
  password = '';
  error = '';
  submitting = false;

  constructor(
    private authService: AuthService,
    private favoritesService: FavoritesService,
    private router: Router
  ) {}

  switchMode(mode: 'login' | 'signup') {
    this.mode = mode;
    this.error = '';
  }

  submit() {
    this.error = '';
    if (!this.email.trim() || !this.password) {
      this.error = 'Please enter both email and password.';
      return;
    }

    this.submitting = true;
    const action$ = this.mode === 'login'
      ? this.authService.login(this.email.trim(), this.password)
      : this.authService.signup(this.email.trim(), this.password);

    action$.subscribe({
      next: () => {
        this.submitting = false;
        this.favoritesService.loadFavorites(true);
        this.router.navigate(['/']);
      },
      error: (err) => {
        this.submitting = false;
        this.error = err?.error?.message || 'Authentication failed. Please try again.';
      }
    });
  }
}
