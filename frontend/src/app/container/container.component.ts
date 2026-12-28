import { Component, OnInit, OnDestroy } from '@angular/core';
import { CardComponent } from './card/card.component';
import { CommonModule } from '@angular/common';
import { HeaderComponent } from "../header/header.component";
import { InfiniteScrollModule } from 'ngx-infinite-scroll';
import { ApodDataService } from '../service/apod-data.service';
import { ResizeService } from '../service/resize.service';
import { ApodData } from '../types/apod.interface';
import { Subject, Subscription } from 'rxjs';
import { debounceTime, distinctUntilChanged, switchMap } from 'rxjs/operators';

@Component({
  selector: 'app-container',
  standalone: true,
  templateUrl: './container.component.html',
  styleUrl: './container.component.css',
  imports: [CommonModule, CardComponent, HeaderComponent, InfiniteScrollModule]
})
export class ContainerComponent implements OnInit, OnDestroy {
  private searchSubject = new Subject<string>();
  private searchSubscription!: Subscription;
  private resizeSubscription!: Subscription;

  loading: boolean = true;
  loadingMore: boolean = false;
  hasMore: boolean = true;
  isSearching: boolean = false;
  apodData: ApodData[] = [];
  offset: number = 0;
  readonly pageSize: number = 6;
  isMobile: boolean = false;

  constructor(private apodService: ApodDataService, private resizeService: ResizeService) {}

  get gridClass(): string {
    return this.isMobile ? 'ui grid one column mobile only row' : 'ui grid three column computer only row';
  }

  ngOnInit() {
    this.isMobile = this.resizeService.isMobile;
    this.resizeSubscription = this.resizeService.isMobile$.subscribe(isMobile => {
      this.isMobile = isMobile;
    });

    this.loadInitialPage();

    this.searchSubscription = this.searchSubject.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      switchMap(searchTerm => {
        const trimmed = searchTerm.trim();
        this.isSearching = trimmed.length > 0;
        this.offset = 0;
        this.hasMore = !this.isSearching;
        this.loading = true;
        if (this.isSearching) {
          return this.apodService.refine(trimmed);
        }
        return this.apodService.getChunksOfAPOD(0, this.pageSize);
      })
    ).subscribe(resp => {
      this.apodData = resp;
      this.offset = resp.length;
      if (!this.isSearching) {
        this.hasMore = resp.length === this.pageSize;
      }
      this.loading = false;
    });
  }

  ngOnDestroy() {
    this.searchSubscription?.unsubscribe();
    this.resizeSubscription?.unsubscribe();
  }

  onScroll() {
    if (this.loading || this.loadingMore || !this.hasMore || this.isSearching) {
      return;
    }

    this.loadingMore = true;
    this.apodService.getChunksOfAPOD(this.offset, this.pageSize).subscribe({
      next: resp => {
        this.apodData = [...this.apodData, ...resp];
        this.offset += resp.length;
        this.hasMore = resp.length === this.pageSize;
        this.loadingMore = false;
      },
      error: () => {
        this.loadingMore = false;
      }
    });
  }

  handleInput(searchTerm: string) {
    this.searchSubject.next(searchTerm);
  }

  private loadInitialPage() {
    this.loading = true;
    this.offset = 0;
    this.hasMore = true;
    this.apodService.getChunksOfAPOD(0, this.pageSize).subscribe({
      next: resp => {
        this.apodData = resp;
        this.offset = resp.length;
        this.hasMore = resp.length === this.pageSize;
        this.loading = false;
      },
      error: () => {
        this.apodData = [];
        this.hasMore = false;
        this.loading = false;
      }
    });
  }
}
