import { Routes } from '@angular/router';
import { ContainerComponent } from './container/container.component';
import { FullrecordComponent } from './container/fullrecord/fullrecord.component';
import { AuthComponent } from './auth/auth.component';
import { authGuard } from './guards/auth.guard';

export const routes: Routes = [
  { path: 'login', component: AuthComponent },
  { path: '', component: ContainerComponent, canActivate: [authGuard] },
  { path: 'fr', component: FullrecordComponent, canActivate: [authGuard] },
  { path: '**', redirectTo: '' }
];
