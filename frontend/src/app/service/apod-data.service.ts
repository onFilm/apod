import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { catchError, map, shareReplay } from 'rxjs/operators';
import { environment } from '../../environments/environment';
import { ApodData } from '../types/apod.interface';

export interface ApodStaticMeta {
  total: number;
  pageSize: number;
  totalPages: number;
  latestDate: string | null;
  oldestDate: string | null;
}

@Injectable({
  providedIn: 'root'
})
export class ApodDataService {
  readonly apiUrl: string = environment.apiUrl;
  readonly staticDataUrl: string = environment.staticDataUrl;
  readonly isStaticMode: boolean = environment.mode === 'static';
  readonly pageSize: number = environment.pageSize || 6;

  private searchIndex$?: Observable<ApodData[]>;
  private yearCache = new Map<string, Observable<ApodData[]>>();

  constructor(private http: HttpClient) {}

  authenticate(): Observable<string | null> {
    if (this.isStaticMode) {
      return of(null);
    }
    // Backend sets an HttpOnly session-id cookie via Set-Cookie header.
    return this.http.get(`${this.apiUrl}/api/v1/authenticate`, { responseType: 'text' }).pipe(
      catchError(() => of(null))
    );
  }

  getChunksOfAPOD(offset: number, limit: number = this.pageSize): Observable<ApodData[]> {
    const safeOffset = Math.max(0, offset);
    if (this.isStaticMode) {
      const pageIndex = Math.floor(safeOffset / limit);
      return this.http
        .get<ApodData[]>(`${this.staticDataUrl}/pages/${pageIndex}.json`)
        .pipe(catchError(() => of([])));
    }

    const params = new HttpParams()
      .set('_sort', 'date')
      .set('_order', 'desc')
      .set('_offset', safeOffset.toString())
      .set('_size', limit.toString());
    return this.http.get<ApodData[]>(`${this.apiUrl}/api/v1/apods`, { params });
  }

  getAPODByDate(date: string): Observable<ApodData> {
    if (this.isStaticMode) {
      const year = date.slice(0, 4);
      let year$ = this.yearCache.get(year);
      if (!year$) {
        year$ = this.http
          .get<ApodData[]>(`${this.staticDataUrl}/years/${year}.json`)
          .pipe(shareReplay(1));
        this.yearCache.set(year, year$);
      }
      return year$.pipe(
        map(records => {
          const match = records.find(item => item.date === date);
          if (!match) {
            throw new Error(`APOD record not found for date ${date}`);
          }
          return match;
        })
      );
    }

    const params = new HttpParams().set('date', date);
    return this.http.get<ApodData>(`${this.apiUrl}/api/v1/apod`, { params });
  }

  refine(searchTerm: string, limit: number = 20): Observable<ApodData[]> {
    const trimmed = searchTerm.trim().toLowerCase();
    if (!trimmed) {
      return this.getChunksOfAPOD(0, this.pageSize);
    }

    if (this.isStaticMode) {
      if (!this.searchIndex$) {
        this.searchIndex$ = this.http
          .get<ApodData[]>(`${this.staticDataUrl}/search-index.json`)
          .pipe(shareReplay(1));
      }
      return this.searchIndex$.pipe(
        map(records =>
          records
            .filter(item =>
              item.title.toLowerCase().includes(trimmed) ||
              item.explanation.toLowerCase().includes(trimmed)
            )
            .slice(0, limit)
        )
      );
    }

    const params = new HttpParams()
      .set('q', searchTerm)
      .set('_size', limit.toString());
    return this.http.get<ApodData[]>(`${this.apiUrl}/api/v1/apods`, { params });
  }
}
