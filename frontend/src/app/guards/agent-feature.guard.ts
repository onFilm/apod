import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { environment } from '../../environments/environment';

export const agentFeatureGuard: CanActivateFn = () => {
  if (environment.features.agentChat) {
    return true;
  }
  return inject(Router).createUrlTree(['/']);
};
