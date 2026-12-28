import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { forkJoin, Observable, of } from 'rxjs';
import { catchError, map, shareReplay, switchMap } from 'rxjs/operators';
import { environment } from '../../environments/environment';
import { ApodData } from '../types/apod.interface';

interface NasaWordPressApod {
  date: string;
  title?: string;
  media_type?: string;
  explanation?: string;
  credit?: string;
  copyright?: string;
  url?: string;
  hdurl?: string;
  basic_html?: string;
}

const NASA_APOD_BASIC_URL = 'https://science.nasa.gov/wp-json/wp/v2/apod-basic';

@Injectable({
  providedIn: 'root'
})
export class ApodDataService {
  readonly apiUrl: string = environment.apiUrl;
  readonly staticDataUrl: string = environment.staticDataUrl;
  readonly isStaticMode: boolean = environment.mode === 'static';
  readonly pageSize: number = environment.pageSize || 6;

  private searchIndex$?: Observable<ApodData[]>;
  private recordCache = new Map<string, Observable<ApodData>>();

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
      const wpPage = pageIndex + 1;
      const params = new HttpParams()
        .set('per_page', limit.toString())
        .set('page', wpPage.toString());

      return this.http.get<NasaWordPressApod[]>(NASA_APOD_BASIC_URL, { params }).pipe(
        map(records => (Array.isArray(records) ? records.map(r => this.normalizeNasaRecord(r)) : [])),
        catchError(() =>
          this.http
            .get<ApodData[]>(`${this.staticDataUrl}/pages/${pageIndex}.json`)
            .pipe(catchError(() => of([])))
        )
      );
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
      const cached = this.recordCache.get(date);
      if (cached) {
        return cached;
      }
      const id = this.toNasaApodId(date);
      const req$ = this.http.get<NasaWordPressApod>(`${NASA_APOD_BASIC_URL}/${id}`).pipe(
        map(record => this.normalizeNasaRecord(record)),
        catchError(() => {
          const year = date.slice(0, 4);
          return this.http.get<ApodData[]>(`${this.staticDataUrl}/years/${year}.json`).pipe(
            map(records => {
              const match = records.find(item => item.date === date);
              if (!match) {
                throw new Error(`APOD record not found for date ${date}`);
              }
              return match;
            })
          );
        }),
        shareReplay(1)
      );
      this.recordCache.set(date, req$);
      return req$;
    }

    const params = new HttpParams().set('date', date);
    return this.http.get<ApodData>(`${this.apiUrl}/api/v1/apod`, { params });
  }

  refine(searchTerm: string, limit: number = 12): Observable<ApodData[]> {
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
        ),
        switchMap(matches => {
          if (matches.length === 0) {
            return of([]);
          }
          // Hydrate live media URLs from science.nasa.gov (legacy apod.nasa.gov redirects to HTML).
          return forkJoin(
            matches.map(item => this.getAPODByDate(item.date).pipe(catchError(() => of(item))))
          );
        })
      );
    }

    const params = new HttpParams()
      .set('q', searchTerm)
      .set('_size', limit.toString());
    return this.http.get<ApodData[]>(`${this.apiUrl}/api/v1/apods`, { params });
  }

  private toNasaApodId(isoDate: string): string {
    // Converts YYYY-MM-DD to YYMMDD expected by /apod-basic/{id}
    const clean = isoDate.replace(/-/g, '');
    return clean.length === 8 ? clean.slice(2) : clean;
  }

  private normalizeNasaRecord(record: NasaWordPressApod): ApodData {
    const html = record.basic_html || '';
    const mediaType = (record.media_type || 'image').toLowerCase();
    const hdurl = this.normalizeUrl(record.hdurl || '');

    let url = hdurl;
    let resolvedType = mediaType;

    if (mediaType === 'video') {
      const embedMatch = html.match(/<iframe[^>]+src=["']([^"']+)["']/i);
      const mp4Match = html.match(/<source[^>]+src=["']([^"']+\.mp4[^"']*)["']/i)
        || html.match(/href=["']([^"']+\.mp4[^"']*)["']/i);
      const videoUrl = this.normalizeUrl(embedMatch?.[1] || mp4Match?.[1] || '');
      if (videoUrl) {
        url = videoUrl;
      } else if (hdurl) {
        // Show the video thumbnail frame when no direct embed URL is present.
        resolvedType = 'image';
        url = hdurl;
      }
    } else {
      const imgMatch = html.match(/<img[^>]+src=["']([^"']+)["']/i);
      const imgUrl = this.normalizeUrl(imgMatch?.[1] || '');
      url = imgUrl || hdurl;
    }

    return {
      date: record.date,
      title: this.stripHtml(record.title || ''),
      explanation: this.stripHtml(record.explanation || '').replace(/^Explanation:\s*/i, ''),
      credit: this.stripHtml(record.credit || record.copyright || ''),
      media_type: resolvedType,
      url,
      hdurl: hdurl || undefined
    };
  }

  private normalizeUrl(raw: string): string {
    const trimmed = raw.trim();
    if (!trimmed) {
      return '';
    }
    if (trimmed.startsWith('//')) {
      return `https:${trimmed}`;
    }
    return trimmed;
  }

  private stripHtml(raw: string): string {
    if (!raw) {
      return '';
    }
    if (typeof DOMParser !== 'undefined') {
      const doc = new DOMParser().parseFromString(raw, 'text/html');
      return (doc.body.textContent || '').replace(/\s+/g, ' ').trim();
    }
    return raw.replace(/<[^>]*>/g, '').replace(/\s+/g, ' ').trim();
  }
}
