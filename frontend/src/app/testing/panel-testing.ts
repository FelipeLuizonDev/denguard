import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Provider } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';
import { API_BASE_URL } from '../core/api/api-config';
import { authInterceptor } from '../core/auth/auth.interceptor';
import { SESSION_KEY } from '../core/auth/session-store';
import { AgentReport, PageResponse, StatusHistoryEntry } from '../core/reports/report-models';

/** Apoio dos testes do painel: sessão de agente, rotas reais e dados fictícios. */
export const API = 'http://api.test';
export const REPORT_ID = '6f1c2a4e-1b7d-4c1e-9f0a-2b3c4d5e6f70';

export interface PanelTest {
  harness: RouterTestingHarness;
  http: HttpTestingController;
  router: Router;
  title: Title;
  /** Elemento raiz, com a casca e a página da rota. */
  root: () => HTMLElement;
  /** Espera o Angular terminar renderização e navegação. */
  stable: () => Promise<void>;
}

/** Sobe as rotas do app com uma sessão de agente válida por uma hora. */
export async function startPanel(role: string | null = 'AGENT', providers: Provider[] = []): Promise<PanelTest> {
  sessionStorage.clear();
  if (role) {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({
        token: 'token-1',
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        role,
        email: 'agente@example.com',
      }),
    );
  }
  TestBed.configureTestingModule({
    providers: [
      provideRouter(routes),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
      ...providers,
    ],
  });
  const harness = await RouterTestingHarness.create();
  document.body.appendChild(harness.fixture.nativeElement);
  return {
    harness,
    http: TestBed.inject(HttpTestingController),
    router: TestBed.inject(Router),
    title: TestBed.inject(Title),
    root: () => harness.fixture.nativeElement as HTMLElement,
    stable: () => harness.fixture.whenStable(),
  };
}

/** Denúncia fictícia vista pelo agente. */
export function agentReport(overrides: Partial<AgentReport> = {}): AgentReport {
  const id = overrides.id ?? REPORT_ID;
  return {
    id,
    status: 'REGISTERED',
    region: { id: '00000000-0000-0000-0000-000000000001', name: 'Americana' },
    description: 'Pneus com água parada no terreno ao lado da escola.',
    latitude: -22.739123,
    longitude: -47.331456,
    photoUrl: `/api/reports/${id}/photo`,
    createdAt: '2026-12-05T13:00:00Z',
    updatedAt: '2026-12-05T13:00:00Z',
    version: 0,
    ...overrides,
  };
}

/** Página da fila com os itens dados. */
export function page(items: AgentReport[], overrides: Partial<PageResponse<AgentReport>> = {}): PageResponse<AgentReport> {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: items.length > 0 ? 1 : 0, ...overrides };
}

/** Item de histórico fictício. */
export function historyEntry(overrides: Partial<StatusHistoryEntry> = {}): StatusHistoryEntry {
  return {
    previousStatus: 'REGISTERED',
    newStatus: 'UNDER_REVIEW',
    note: 'Equipe agendada para vistoria.',
    createdAt: '2026-12-06T09:30:00Z',
    responsibleId: '11111111-1111-1111-1111-111111111111',
    ...overrides,
  };
}

/** Corpo de erro padrão da API. */
export function apiError(status: number, code: string, message: string, fields: Record<string, string> = {}) {
  return { body: { status, code, message, fields, requestId: 'req-123' }, init: { status, statusText: code } };
}

/** Texto aparado do primeiro elemento que casa com o seletor. */
export function text(el: ParentNode, selector: string): string {
  return el.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
}

/** Textos aparados de todos os elementos que casam com o seletor. */
export function texts(el: ParentNode, selector: string): string[] {
  return Array.from(el.querySelectorAll(selector)).map((node) => node.textContent?.replace(/\s+/g, ' ').trim() ?? '');
}
