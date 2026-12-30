import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Store } from '@ngrx/store';
import { of } from 'rxjs';
import { catchError, tap } from 'rxjs/operators';
import { environment } from '../../environments/environment';
import { apodActions } from '../store/apod.action';

@Injectable({
  providedIn: 'root'
})
export class FavoritesService {
  private readonly enabled = environment.features.auth;
  private readonly apiUrl = environment.apiUrl;
  private loaded = false;

  constructor(private http: HttpClient, private store: Store) {}

  loadFavorites(force: boolean = false): void {
    if (!this.enabled || (this.loaded && !force)) {
      return;
    }
    this.loaded = true;
    this.http.get<string[]>(`${this.apiUrl}/api/v1/favorites`).pipe(
      tap(dates => {
        for (const date of dates) {
          this.store.dispatch(apodActions['[APOD]Like']({ date }));
        }
      }),
      catchError(() => {
        this.loaded = false;
        return of([]);
      })
    ).subscribe();
  }

  like(date: string): void {
    this.store.dispatch(apodActions['[APOD]Like']({ date }));
    if (this.enabled) {
      this.http.post<void>(`${this.apiUrl}/api/v1/favorites/${date}`, {}).pipe(
        catchError(() => of(undefined))
      ).subscribe();
    }
  }

  unlike(date: string): void {
    this.store.dispatch(apodActions['[APOD]Unlike']({ date }));
    if (this.enabled) {
      this.http.delete<void>(`${this.apiUrl}/api/v1/favorites/${date}`).pipe(
        catchError(() => of(undefined))
      ).subscribe();
    }
  }

  resetCache(): void {
    this.loaded = false;
  }
}
