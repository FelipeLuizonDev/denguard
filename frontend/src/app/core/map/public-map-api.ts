import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, expand, last, map, scan } from 'rxjs';
import { API_BASE_URL } from '../api/api-config';
import { PageResponse } from '../reports/report-models';
import { MapPoint, Region } from './map-models';

/** Teto de páginas buscadas para o mapa (P4 da T1.16): 10 de 100 pontos. */
export const MAX_MAP_PAGES = 10;
const MAP_PAGE_SIZE = 100;

/** Pontos reunidos de todas as páginas buscadas. */
export interface PointsLoad {
  points: MapPoint[];
  totalItems: number;
  /** Há mais pontos do que os buscados. */
  truncated: boolean;
}

/** Rotas públicas usadas pelo mapa: regiões (T1.04) e pontos aproximados (T1.09). */
@Injectable({ providedIn: 'root' })
export class PublicMapApi {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  regions(): Observable<Region[]> {
    return this.http.get<Region[]>(`${this.apiBaseUrl}/api/public/regions`);
  }

  /** Busca as páginas em sequência, até a última ou até {@link MAX_MAP_PAGES}, e entrega tudo de uma vez. */
  openPoints(): Observable<PointsLoad> {
    return this.page(0).pipe(
      expand((response) => {
        const next = response.page + 1;
        return next < response.totalPages && next < MAX_MAP_PAGES ? this.page(next) : EMPTY;
      }),
      scan(
        (acc, response) => ({
          points: [...acc.points, ...response.items],
          totalItems: response.totalItems,
          pages: response.page + 1,
          totalPages: response.totalPages,
        }),
        { points: [] as MapPoint[], totalItems: 0, pages: 0, totalPages: 0 },
      ),
      last(),
      map(({ points, totalItems, pages, totalPages }) => ({ points, totalItems, truncated: pages < totalPages })),
    );
  }

  private page(page: number): Observable<PageResponse<MapPoint>> {
    const params = new HttpParams().set('page', page).set('size', MAP_PAGE_SIZE);
    return this.http.get<PageResponse<MapPoint>>(`${this.apiBaseUrl}/api/public/map`, { params });
  }
}
