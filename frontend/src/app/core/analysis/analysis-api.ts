import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../api/api-config';
import { Analysis, WindowDays } from './analysis-models';

/** Rotas de análise do agente (T1.10). */
@Injectable({ providedIn: 'root' })
export class AnalysisApi {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  /** Pede a análise; a API responde 202 com o job novo ou com o igual já em andamento. */
  request(regionId: string, windowDays: WindowDays): Observable<Analysis> {
    return this.http.post<Analysis>(`${this.apiBaseUrl}/api/analyses`, { regionId, windowDays });
  }

  get(id: string): Observable<Analysis> {
    return this.http.get<Analysis>(`${this.apiBaseUrl}/api/analyses/${encodeURIComponent(id)}`);
  }
}
