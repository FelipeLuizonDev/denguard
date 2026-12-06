import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_BASE_URL } from '../api/api-config';
import { authInterceptor } from '../auth/auth.interceptor';
import { SESSION_KEY } from '../auth/session-store';
import { AnalysisApi } from './analysis-api';

const API = 'http://api.test';

function setup() {
  sessionStorage.setItem(
    SESSION_KEY,
    JSON.stringify({ token: 'token-1', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), role: 'AGENT', email: 'a@example.com' }),
  );
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
    ],
  });
  return { api: TestBed.inject(AnalysisApi), http: TestBed.inject(HttpTestingController) };
}

describe('AnalysisApi', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    sessionStorage.clear();
  });

  it('scn_rf09_41_requestsWithRegionAndWindow', () => {
    const { api, http } = setup();

    api.request('region-1', 14).subscribe();
    const request = http.expectOne(`${API}/api/analyses`);

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ regionId: 'region-1', windowDays: 14 });
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-1');
  });

  it('scn_rf09_42_readsTheJob', () => {
    const { api, http } = setup();

    api.get('job/1').subscribe();

    expect(http.expectOne(`${API}/api/analyses/job%2F1`).request.method).toBe('GET');
  });
});
