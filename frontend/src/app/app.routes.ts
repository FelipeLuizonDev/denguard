import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './core/auth/auth.guards';
import { AuthService } from './core/auth/auth.service';
import { LoginPage } from './features/login/login-page';
import { PanelShell } from './features/panel/panel-shell';
import { ReportDetailPage } from './features/reports/report-detail-page';
import { ReportListPage } from './features/reports/report-list-page';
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
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'reports' },
      { path: 'reports', title: 'Denúncias | Denguard', component: ReportListPage },
      { path: 'reports/:id', title: 'Denúncia | Denguard', component: ReportDetailPage },
      {
        path: 'map',
        title: 'Mapa | Denguard',
        loadComponent: () => import('./features/map/map-page').then((module) => module.MapPage),
      },
      {
        path: 'analyses/new',
        title: 'Nova análise | Denguard',
        loadComponent: () => import('./features/analysis/analysis-request-page').then((module) => module.AnalysisRequestPage),
      },
      {
        path: 'analyses/:id',
        title: 'Análise | Denguard',
        loadComponent: () => import('./features/analysis/analysis-page').then((module) => module.AnalysisPage),
      },
    ],
  },
  { path: '**', title: 'Página não encontrada | Denguard', component: NotFoundPage },
];
