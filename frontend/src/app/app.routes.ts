import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './core/auth/auth.guards';
import { AuthService } from './core/auth/auth.service';
import { LoginPage } from './features/login/login-page';
import { PanelHome } from './features/panel/panel-home';
import { PanelShell } from './features/panel/panel-shell';
import { NotFoundPage } from './shared/not-found-page';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    redirectTo: () => (inject(AuthService).isAgent() ? '/panel' : '/login'),
  },
  { path: 'login', title: 'Entrar | Denguard', canActivate: [guestGuard], component: LoginPage },
  {
    path: 'panel',
    canActivate: [authGuard, roleGuard('AGENT')],
    component: PanelShell,
    children: [{ path: '', title: 'Painel | Denguard', component: PanelHome }],
  },
  { path: '**', title: 'Página não encontrada | Denguard', component: NotFoundPage },
];
