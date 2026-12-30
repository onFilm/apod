import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs/operators';
import { AuthService } from '../service/auth.service';
import { environment } from '../../environments/environment';

export const authGuard: CanActivateFn = () => {
  if (!environment.features.auth) {
    return true;
  }
  const authService = inject(AuthService);
  const router = inject(Router);
  return authService.ensureSession().pipe(
    map(authenticated => (authenticated ? true : router.createUrlTree(['/login'])))
  );
};
