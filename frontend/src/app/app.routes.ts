import { Routes } from '@angular/router';
import { ContainerComponent } from './container/container.component';
import { FullrecordComponent } from './container/fullrecord/fullrecord.component';
import { AuthComponent } from './auth/auth.component';
import { AskComponent } from './ask/ask.component';
import { authGuard } from './guards/auth.guard';
import { agentFeatureGuard } from './guards/agent-feature.guard';

export const routes: Routes = [
  { path: 'login', component: AuthComponent },
  { path: '', component: ContainerComponent, canActivate: [authGuard] },
  { path: 'fr', component: FullrecordComponent, canActivate: [authGuard] },
  { path: 'ask', component: AskComponent, canActivate: [agentFeatureGuard, authGuard] },
  { path: '**', redirectTo: '' }
];
