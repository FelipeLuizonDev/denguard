import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_BASE_URL } from '../api/api-config';
import { authInterceptor } from '../auth/auth.interceptor';
import { SESSION_KEY } from '../auth/session-store';
import { ReportApi } from './report-api';

const API = 'http://api.test';
const ID = '6f1c2a4e-1b7d-4c1e-9f0a-2b3c4d5e6f70';

function setup() {
  sessionStorage.setItem(
    SESSION_KEY,
    JSON.stringify({
      token: 'token-1',
      expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      role: 'AGENT',
      email: 'agente@example.com',
    }),
  );
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
    ],
  });
  return { api: TestBed.inject(ReportApi), http: TestBed.inject(HttpTestingController) };
}

describe('ReportApi', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    sessionStorage.clear();
  });

  it('scn_rf07_11_listsTheQueueWithPageSize20', () => {
    const { api, http } = setup();

    api.queue({ status: null, page: 0 }).subscribe();
    api.queue({ status: 'UNDER_REVIEW', page: 2 }).subscribe();

    expect(http.expectOne(`${API}/api/agent/reports?page=0&size=20`).request.method).toBe('GET');
    expect(http.expectOne(`${API}/api/agent/reports?status=UNDER_REVIEW&page=2&size=20`).request.method).toBe('GET');
  });

  it('scn_rf07_14_readsDetailAndHistory', () => {
    const { api, http } = setup();

    api.get(ID).subscribe();
    api.history(ID).subscribe();

    expect(http.expectOne(`${API}/api/reports/${ID}`).request.method).toBe('GET');
    expect(http.expectOne(`${API}/api/reports/${ID}/history`).request.method).toBe('GET');
  });

  it('scn_rf07_15_photoIsABlobWithTheToken', () => {
    const { api, http } = setup();
    let received: Blob | undefined;

    api.photo(`/api/reports/${ID}/photo`).subscribe((blob) => (received = blob));
    const request = http.expectOne(`${API}/api/reports/${ID}/photo`);
    request.flush(new Blob(['x'], { type: 'image/png' }));

    expect(request.request.responseType).toBe('blob');
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-1');
    expect(received?.type).toBe('image/png');
  });

  it('scn_rf07_15_photoOutsideTheApiIsRefused', () => {
    const { api } = setup();
    const failures: unknown[] = [];

    api.photo('//evil.example/x.png').subscribe({ error: (e: unknown) => failures.push(e) });
    api.photo('https://evil.example/x.png').subscribe({ error: (e: unknown) => failures.push(e) });

    expect(failures).toHaveLength(2);
  });

  it('scn_rf07_18_changesStatusWithPatch', () => {
    const { api, http } = setup();

    api.changeStatus(ID, { status: 'UNDER_REVIEW', note: 'Vistoria agendada.', version: 0 }).subscribe();
    const request = http.expectOne(`${API}/api/reports/${ID}/status`);

    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ status: 'UNDER_REVIEW', note: 'Vistoria agendada.', version: 0 });
  });
});
