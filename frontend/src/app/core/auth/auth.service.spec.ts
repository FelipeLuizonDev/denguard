import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { API_BASE_URL } from '../api/api-config';
import { LOGOUT_MESSAGE, SESSION_EXPIRED_MESSAGE } from './auth-messages';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { SESSION_KEY } from './session-store';

const API = 'http://api.test';
const NOW = Date.parse('2026-12-06T12:00:00Z');
const EXPIRES = '2026-12-06T12:30:00Z';

function setup(): { auth: AuthService; http: HttpTestingController; router: Router } {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
    ],
  });
  const router = TestBed.inject(Router);
  vi.spyOn(router, 'navigate').mockResolvedValue(true);
  return { auth: TestBed.inject(AuthService), http: TestBed.inject(HttpTestingController), router };
}

function loginAs(auth: AuthService, http: HttpTestingController, role: string): string[] {
  const outcomes: string[] = [];
  auth.login('agente@example.com', 'senha-forte-123').subscribe((outcome) => outcomes.push(outcome));
  const request = http.expectOne(`${API}/api/auth/login`);
  expect(request.request.method).toBe('POST');
  expect(request.request.body).toEqual({ email: 'agente@example.com', password: 'senha-forte-123' });
  request.flush({ token: 'token-1', type: 'Bearer', expiresAt: EXPIRES, role });
  return outcomes;
}

describe('AuthService', () => {
  beforeEach(() => {
    sessionStorage.clear();
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
    vi.setSystemTime(NOW);
  });

  afterEach(() => {
    vi.useRealTimers();
    TestBed.inject(HttpTestingController).verify();
  });

  it('scn_rf02_9_agentLoginStartsTheSession', () => {
    const { auth, http } = setup();

    expect(loginAs(auth, http, 'AGENT')).toEqual(['AGENT']);

    expect(auth.session()).toEqual({
      token: 'token-1',
      expiresAt: EXPIRES,
      role: 'AGENT',
      email: 'agente@example.com',
    });
    expect(auth.isAgent()).toBe(true);
    expect(sessionStorage.getItem(SESSION_KEY)).toContain('token-1');
    expect(sessionStorage.getItem(SESSION_KEY)).not.toContain('senha');
  });

  it.each(['CITIZEN', 'ADMIN'])('scn_rf02_13_%sIsNotKeptAndNotLoggedOut', (role) => {
    const { auth, http } = setup();

    expect(loginAs(auth, http, role)).toEqual(['NOT_AGENT']);

    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
    http.expectNone(`${API}/api/auth/logout`);
  });

  it('scn_rf02_16_storedSessionIsRestoredOnStartup', () => {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({ token: 't', expiresAt: EXPIRES, role: 'AGENT', email: 'a@b.c' }),
    );

    const { auth } = setup();

    expect(auth.session()?.token).toBe('t');
  });

  it('scn_rf02_16_expiredStoredSessionIsDiscardedOnStartup', () => {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({ token: 't', expiresAt: '2026-12-06T11:59:59Z', role: 'AGENT', email: 'a@b.c' }),
    );

    const { auth } = setup();

    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });

  it('scn_rf02_16_sessionEndsAtExpiresAt', () => {
    const { auth, http, router } = setup();
    loginAs(auth, http, 'AGENT');

    vi.advanceTimersByTime(30 * 60 * 1000 - 1);
    expect(auth.session()).not.toBeNull();
    vi.advanceTimersByTime(1);

    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: {} });
    expect(auth.takeNotice()).toBe(SESSION_EXPIRED_MESSAGE);
    expect(auth.takeNotice()).toBeNull();
  });

  it('scn_rf02_17_logoutCallsTheApiWithTheTokenAndEndsTheSession', () => {
    const { auth, http, router } = setup();
    loginAs(auth, http, 'AGENT');

    auth.logout().subscribe();
    const request = http.expectOne(`${API}/api/auth/logout`);
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-1');
    request.flush(null, { status: 204, statusText: 'No Content' });

    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: {} });
    expect(auth.takeNotice()).toBe(LOGOUT_MESSAGE);
  });

  it.each([
    ['network', 0],
    ['unauthorized', 401],
    ['server', 500],
  ])('scn_rf02_17_logoutEndsTheSessionEvenOn %s failure', (_name, status) => {
    const { auth, http } = setup();
    loginAs(auth, http, 'AGENT');

    let completed = false;
    auth.logout().subscribe({ complete: () => (completed = true) });
    const request = http.expectOne(`${API}/api/auth/logout`);
    if (status === 0) {
      request.error(new ProgressEvent('error'));
    } else {
      request.flush({}, { status, statusText: 'Erro' });
    }

    expect(completed).toBe(true);
    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });

  it('scn_rf02_15_expireKeepsASafeReturnUrl', () => {
    const { auth, http, router } = setup();
    loginAs(auth, http, 'AGENT');

    auth.expire('/panel/reports');

    expect(auth.session()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], {
      queryParams: { returnUrl: '/panel/reports' },
    });
  });
});
