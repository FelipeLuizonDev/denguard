import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';
import { API_BASE_URL } from './core/api/api-config';
import { authInterceptor } from './core/auth/auth.interceptor';
import { SESSION_KEY } from './core/auth/session-store';

const API = 'http://api.test';

async function start(role: string | null) {
  sessionStorage.clear();
  if (role) {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({ token: 'token-1', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), role, email: 'agente@example.com' }),
    );
  }
  TestBed.configureTestingModule({
    providers: [
      provideRouter(routes),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
    ],
  });
  const harness = await RouterTestingHarness.create();
  return { harness, router: TestBed.inject(Router), title: TestBed.inject(Title) };
}

describe('routes', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  const QUEUE = `${API}/api/agent/reports?page=0&size=20`;
  const emptyQueue = { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 };

  it('scn_rf02_18_rootGoesToLoginWithoutSession', async () => {
    const { harness, router, title } = await start(null);

    await harness.navigateByUrl('/');

    expect(router.url).toBe('/login');
    expect(title.getTitle()).toBe('Entrar | Denguard');
  });

  it('scn_rf02_18_rootGoesToPanelForAgent', async () => {
    const { harness, router } = await start('AGENT');

    await harness.navigateByUrl('/');
    TestBed.inject(HttpTestingController).expectOne(QUEUE).flush(emptyQueue);

    expect(router.url).toBe('/panel/reports');
  });

  it('scn_rf02_18_panelWithoutSessionGoesToLoginWithReturnUrl', async () => {
    const { harness, router } = await start(null);

    await harness.navigateByUrl('/panel');

    expect(router.url).toBe('/login?returnUrl=%2Fpanel%2Freports');
  });

  it('scn_rf02_9_agentSeesThePanelShell', async () => {
    const { harness, router, title } = await start('AGENT');

    await harness.navigateByUrl('/panel');
    TestBed.inject(HttpTestingController).expectOne(QUEUE).flush(emptyQueue);
    await harness.fixture.whenStable();
    const page = harness.fixture.nativeElement as HTMLElement;

    expect(router.url).toBe('/panel/reports');
    expect(title.getTitle()).toBe('Denúncias | Denguard');
    expect(page.querySelector('h1')?.textContent).toContain('Denúncias');
    expect(page.textContent).toContain('agente@example.com');
    expect(page.querySelector('button')?.textContent?.trim()).toBe('Sair');
  });

  it('scn_rf02_18_citizenSessionIsRejectedFromThePanel', async () => {
    const { harness, router } = await start('CITIZEN');

    await harness.navigateByUrl('/panel');

    expect(router.url).toBe('/login');
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });

  it('scn_rf02_18_agentOnLoginGoesToPanel', async () => {
    const { harness, router } = await start('AGENT');

    await harness.navigateByUrl('/login');
    TestBed.inject(HttpTestingController).expectOne(QUEUE).flush(emptyQueue);

    expect(router.url).toBe('/panel/reports');
  });

  it('scn_rf02_18_unknownPathShowsNotFound', async () => {
    const { harness, title } = await start(null);

    await harness.navigateByUrl('/nao-existe');

    expect((harness.routeNativeElement as HTMLElement).textContent).toContain('Página não encontrada');
    expect(title.getTitle()).toBe('Página não encontrada | Denguard');
  });

  it('scn_rf02_17_logoutFromTheShellCallsTheApi', async () => {
    const { harness, router } = await start('AGENT');
    await harness.navigateByUrl('/panel');
    TestBed.inject(HttpTestingController).expectOne(QUEUE).flush(emptyQueue);
    await harness.fixture.whenStable();

    (harness.fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('header button')?.click();
    TestBed.inject(HttpTestingController).expectOne(`${API}/api/auth/logout`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();

    expect(router.url).toBe('/login');
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });
});
