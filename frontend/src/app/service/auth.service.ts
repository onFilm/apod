import { Injectable, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { catchError, map, tap } from 'rxjs/operators';
import { environment } from '../../environments/environment';

export interface AuthUser {
  id: string;
  email: string;
}

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  readonly enabled = environment.features.auth;
  private readonly apiUrl = environment.apiUrl;

  readonly user = signal<AuthUser | null>(null);
  readonly checked = signal<boolean>(!environment.features.auth);

  constructor(private http: HttpClient) {}

  ensureSession(): Observable<boolean> {
    if (!this.enabled) {
      return of(true);
    }
    if (this.user()) {
      return of(true);
    }
    return this.http.get<AuthUser>(`${this.apiUrl}/api/v1/auth/me`).pipe(
      tap(user => {
        this.user.set(user);
        this.checked.set(true);
      }),
      map(() => true),
      catchError(() => {
        this.user.set(null);
        this.checked.set(true);
        return of(false);
      })
    );
  }

  login(email: string, password: string): Observable<AuthUser> {
    return this.http
      .post<AuthUser>(`${this.apiUrl}/api/v1/auth/login`, { email, password })
      .pipe(tap(user => {
        this.user.set(user);
        this.checked.set(true);
      }));
  }

  signup(email: string, password: string): Observable<AuthUser> {
    return this.http
      .post<AuthUser>(`${this.apiUrl}/api/v1/auth/signup`, { email, password })
      .pipe(tap(user => {
        this.user.set(user);
        this.checked.set(true);
      }));
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/api/v1/auth/logout`, {}).pipe(
      tap(() => this.user.set(null)),
      catchError(() => {
        this.user.set(null);
        return of(undefined);
      })
    );
  }
}
