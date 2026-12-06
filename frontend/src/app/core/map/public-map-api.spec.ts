import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_BASE_URL } from '../api/api-config';
import { authInterceptor } from '../auth/auth.interceptor';
import { MapPoint } from './map-models';
import { MAX_MAP_PAGES, PointsLoad, PublicMapApi } from './public-map-api';

const API = 'http://api.test';
const MAP = `${API}/api/public/map`;

function setup() {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
    ],
  });
  return { api: TestBed.inject(PublicMapApi), http: TestBed.inject(HttpTestingController) };
}

function points(page: number, count: number): MapPoint[] {
  return Array.from({ length: count }, (_, i) => ({
    publicId: `p${page}-${i}`,
    region: { id: 'r', name: 'Americana' },
    latitude: -22.739,
    longitude: -47.331,
    status: 'REGISTERED' as const,
  }));
}

function pageBody(page: number, totalPages: number, totalItems: number, count = 1) {
  return { items: points(page, count), page, size: 100, totalItems, totalPages };
}

describe('PublicMapApi', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('scn_rf04_8_readsTheRegions', () => {
    const { api, http } = setup();
    let names: string[] = [];

    api.regions().subscribe((regions) => (names = regions.map((r) => r.name)));
    http.expectOne(`${API}/api/public/regions`).flush([{ id: 'r', name: 'Americana', bounds: { latMin: 0, latMax: 1, lonMin: 0, lonMax: 1 } }]);

    expect(names).toEqual(['Americana']);
  });

  it('scn_rf04_8_fetchesEveryPageInOrder', () => {
    const { api, http } = setup();
    let result: PointsLoad | undefined;

    api.openPoints().subscribe((load) => (result = load));
    http.expectOne(`${MAP}?page=0&size=100`).flush(pageBody(0, 3, 250, 100));
    http.expectOne(`${MAP}?page=1&size=100`).flush(pageBody(1, 3, 250, 100));
    expect(result).toBeUndefined();
    http.expectOne(`${MAP}?page=2&size=100`).flush(pageBody(2, 3, 250, 50));

    expect(result?.points).toHaveLength(250);
    expect(result?.totalItems).toBe(250);
    expect(result?.truncated).toBe(false);
  });

  it('scn_rf04_8_stopsAtTenPages', () => {
    const { api, http } = setup();
    let result: PointsLoad | undefined;

    api.openPoints().subscribe((load) => (result = load));
    for (let page = 0; page < MAX_MAP_PAGES; page++) {
      http.expectOne(`${MAP}?page=${page}&size=100`).flush(pageBody(page, 15, 1450, 100));
    }

    expect(MAX_MAP_PAGES).toBe(10);
    expect(result?.points).toHaveLength(1000);
    expect(result?.totalItems).toBe(1450);
    expect(result?.truncated).toBe(true);
  });

  it('scn_rf04_8_emptyMapIsOnePage', () => {
    const { api, http } = setup();
    let result: PointsLoad | undefined;

    api.openPoints().subscribe((load) => (result = load));
    http.expectOne(`${MAP}?page=0&size=100`).flush({ items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 });

    expect(result).toEqual({ points: [], totalItems: 0, truncated: false });
  });
});
