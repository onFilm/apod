import { Component, EventEmitter, Input, Output, OnInit, OnDestroy } from '@angular/core';
import { SearchComponent } from '../search/search.component';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { Store } from '@ngrx/store';
import { selectTotalLikedImages } from '../store/apod.reducer';
import { Observable, Subscription } from 'rxjs';
import { ResizeService } from '../service/resize.service';
import { AuthService } from '../service/auth.service';
import { FavoritesService } from '../service/favorites.service';
import { environment } from '../../environments/environment';

@Component({
  selector: 'app-header',
  standalone: true,
  templateUrl: './header.component.html',
  styleUrl: './header.component.css',
  imports: [CommonModule, RouterModule, SearchComponent]
})
export class HeaderComponent implements OnInit, OnDestroy {
  @Input() searchBox: boolean = true;
  @Output() search = new EventEmitter<string>();

  totalLikedImages$: Observable<number>;
  isMobile: boolean = false;
  readonly agentChatEnabled: boolean = environment.features.agentChat;
  private resizeSubscription!: Subscription;

  constructor(
    private store: Store,
    private resizeService: ResizeService,
    public authService: AuthService,
    private favoritesService: FavoritesService,
    private router: Router
  ) {
    this.totalLikedImages$ = this.store.select(selectTotalLikedImages);
  }

  ngOnInit() {
    this.isMobile = this.resizeService.isMobile;
    this.resizeSubscription = this.resizeService.isMobile$.subscribe(isMobile => {
      this.isMobile = isMobile;
    });
    if (this.authService.enabled && this.authService.user()) {
      this.favoritesService.loadFavorites();
    }
  }

  ngOnDestroy() {
    this.resizeSubscription?.unsubscribe();
  }

  handleSearch(event: string) {
    this.search.emit(event);
  }

  logout() {
    this.authService.logout().subscribe(() => {
      this.favoritesService.resetCache();
      this.router.navigate(['/login']);
    });
  }
}
