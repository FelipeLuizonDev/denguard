import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { API_BASE_URL } from '../api/api-config';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { SESSION_KEY } from './session-store';

const API = 'http://api.test';

function setup(withSession: boolean) {
  sessionStorage.clear();
  if (withSession) {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({ token: 'token-1', expiresAt: '2999-01-01T00:00:00Z', role: 'AGENT', email: 'a@b.c' }),
    );
  }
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
  vi.spyOn(router, 'url', 'get').mockReturnValue('/panel/reports');
  return {
    client: TestBed.inject(HttpClient),
    http: TestBed.inject(HttpTestingController),
    auth: TestBed.inject(AuthService),
    router,
  };
}

describe('authInterceptor', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('scn_rf02_14_addsBearerOnlyToTheApi', () => {
    const { client, http } = setup(true);

    client.get(`${API}/api/agent/reports`).subscribe();
    client.get('https://tiles.example/1/2/3.png').subscribe();
    client.get('http://api.test.evil.example/api/x').subscribe();

    expect(http.expectOne(`${API}/api/agent/reports`).request.headers.get('Authorization')).toBe('Bearer token-1');
    expect(http.expectOne('https://tiles.example/1/2/3.png').request.headers.has('Authorization')).toBe(false);
    expect(http.expectOne('http://api.test.evil.example/api/x').request.headers.has('Authorization')).toBe(false);
  });

  it('scn_rf02_14_loginNeverCarriesAToken', () => {
    const { client, http } = setup(true);

    client.post(`${API}/api/auth/login`, {}).subscribe();

    expect(http.expectOne(`${API}/api/auth/login`).request.headers.has('Authorization')).toBe(false);
  });

  it('scn_rf02_14_noSessionNoToken', () => {
    const { client, http } = setup(false);

    client.get(`${API}/api/public/prevention`).subscribe();

    expect(http.expectOne(`${API}/api/public/prevention`).request.headers.has('Authorization')).toBe(false);
  });

  it('scn_rf02_15_unauthorizedEndsTheSessionAndKeepsTheRoute', () => {
    const { client, http, auth, router } = setup(true);
    let failed = false;

    client.get(`${API}/api/agent/reports`).subscribe({ error: () => (failed = true) });
    http.expectOne(`${API}/api/agent/reports`).flush({ code: 'UNAUTHENTICATED', message: 'x' }, { status: 401, statusText: 'Unauthorized' });

    expect(failed).toBe(true);
    expect(auth.session()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { returnUrl: '/panel/reports' } });
  });

  it('scn_rf02_15_forbiddenKeepsTheSession', () => {
    const { client, http, auth, router } = setup(true);
    let failed = false;

    client.get(`${API}/api/agent/reports`).subscribe({ error: () => (failed = true) });
    http.expectOne(`${API}/api/agent/reports`).flush({ code: 'ACCESS_DENIED', message: 'x' }, { status: 403, statusText: 'Forbidden' });

    expect(failed).toBe(true);
    expect(auth.session()).not.toBeNull();
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('scn_rf02_15_unauthorizedLoginDoesNotTouchTheSession', () => {
    const { client, http, router } = setup(false);

    client.post(`${API}/api/auth/login`, {}).subscribe({ error: () => undefined });
    http.expectOne(`${API}/api/auth/login`).flush({ code: 'INVALID_CREDENTIALS', message: 'x' }, { status: 401, statusText: 'Unauthorized' });

    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('scn_rf02_15_unauthorizedFromAnotherHostIsIgnored', () => {
    const { client, http, auth } = setup(true);

    client.get('https://tiles.example/x').subscribe({ error: () => undefined });
    http.expectOne('https://tiles.example/x').flush('', { status: 401, statusText: 'Unauthorized' });

    expect(auth.session()).not.toBeNull();
  });
});
