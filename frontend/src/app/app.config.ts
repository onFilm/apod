import { ApplicationConfig, isDevMode, APP_INITIALIZER } from '@angular/core';
import { provideRouter } from '@angular/router';

import { routes } from './app.routes';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideState, provideStore } from '@ngrx/store';
import { provideStoreDevtools } from '@ngrx/store-devtools';
import { apodReducer } from './store/apod.reducer';
import { ApodDataService } from './service/apod-data.service';
import { authInterceptor } from './service/auth.interceptor';
import { environment } from '../environments/environment';

export function initializeApp(apodService: ApodDataService) {
  return () => apodService.authenticate();
}

const apiAuthProviders = environment.mode === 'api'
  ? [{
      provide: APP_INITIALIZER,
      useFactory: initializeApp,
      deps: [ApodDataService],
      multi: true
    }]
  : [];

export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes),
    provideStore(),
    provideHttpClient(withInterceptors([authInterceptor])),
    ...apiAuthProviders,
    provideState("apod", apodReducer),
    provideStoreDevtools({
      maxAge: 25,
      logOnly: !isDevMode(),
      autoPause: true,
      trace: false,
      traceLimit: 75,
      connectInZone: true
    })
  ]
};
