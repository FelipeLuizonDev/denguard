import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { API_BASE_URL } from '../api/api-config';
import { QueueQuery } from './queue-query';
import { AgentReport, ChangeStatusRequest, PageResponse, StatusHistoryEntry } from './report-models';

/** Tamanho fixo da página da fila. */
export const QUEUE_PAGE_SIZE = 20;

/** Rotas de atendimento usadas pelo painel (T1.07 e T1.08). O token entra pelo interceptor. */
@Injectable({ providedIn: 'root' })
export class ReportApi {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  /** Fila do agente, das mais antigas para as mais novas, filtrada por um status ou por nenhum. */
  queue(query: QueueQuery): Observable<PageResponse<AgentReport>> {
    let params = new HttpParams();
    if (query.status) {
      params = params.set('status', query.status);
    }
    params = params.set('page', query.page).set('size', QUEUE_PAGE_SIZE);
    return this.http.get<PageResponse<AgentReport>>(`${this.apiBaseUrl}/api/agent/reports`, { params });
  }

  /** Detalhe com `version`. */
  get(id: string): Observable<AgentReport> {
    return this.http.get<AgentReport>(`${this.apiBaseUrl}/api/reports/${encodeURIComponent(id)}`);
  }

  /** Histórico em ordem cronológica. */
  history(id: string): Observable<StatusHistoryEntry[]> {
    return this.http.get<StatusHistoryEntry[]>(`${this.apiBaseUrl}/api/reports/${encodeURIComponent(id)}/history`);
  }

  /** Muda o status com nota e a `version` lida. */
  changeStatus(id: string, body: ChangeStatusRequest): Observable<AgentReport> {
    return this.http.patch<AgentReport>(`${this.apiBaseUrl}/api/reports/${encodeURIComponent(id)}/status`, body);
  }

  /**
   * Foto como `Blob`: a rota exige token, então não pode ir direto num `<img src>`. O `photoUrl` é relativo à
   * URL base da API; qualquer outro formato é recusado sem requisição.
   */
  photo(photoUrl: string): Observable<Blob> {
    if (!photoUrl.startsWith('/') || photoUrl.startsWith('//')) {
      return throwError(() => new Error('photoUrl fora da API'));
    }
    return this.http.get(`${this.apiBaseUrl}${photoUrl}`, { responseType: 'blob' });
  }
}
