import { InjectionToken } from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { ApiProblem, readApiError } from '../api/api-error';
import { isFinal } from './analysis-labels';
import { Analysis } from './analysis-models';

/** Ritmo do acompanhamento (P3 da T1.16). */
export interface TrackOptions {
  intervalMs: number;
  maxDurationMs: number;
  maxFailures: number;
}

export const TRACK_DEFAULTS: TrackOptions = { intervalMs: 3_000, maxDurationMs: 10 * 60_000, maxFailures: 3 };

/** Ritmo usado pela tela de análise; os testes trocam por intervalos curtos. */
export const TRACK_OPTIONS = new InjectionToken<TrackOptions>('TRACK_OPTIONS', { providedIn: 'root', factory: () => TRACK_DEFAULTS });

export type TrackEvent =
  | { type: 'update'; analysis: Analysis }
  /** Falha passageira (rede ou 5xx); o acompanhamento continua. */
  | { type: 'error'; problem: ApiProblem; failures: number }
  /** Erro definitivo (4xx, como 404); o acompanhamento termina. */
  | { type: 'fatal'; problem: ApiProblem }
  | { type: 'stopped'; reason: 'timeout' | 'failures' };

/**
 * Acompanha o job: consulta já, e depois a cada intervalo, um pedido por vez (o próximo só sai depois da
 * resposta do anterior). Termina no estado final, num erro 4xx, depois de `maxFailures` falhas seguidas ou de
 * `maxDurationMs` sem estado final. Cancelar a assinatura para tudo.
 */
export function trackAnalysis(load: () => Observable<Analysis>, options: TrackOptions = TRACK_DEFAULTS): Observable<TrackEvent> {
  return new Observable<TrackEvent>((subscriber) => {
    const startedAt = Date.now();
    let failures = 0;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let request: Subscription | undefined;

    const schedule = () => {
      if (Date.now() - startedAt >= options.maxDurationMs) {
        subscriber.next({ type: 'stopped', reason: 'timeout' });
        subscriber.complete();
        return;
      }
      timer = setTimeout(tick, options.intervalMs);
    };

    const tick = () => {
      request = load().subscribe({
        next: (analysis) => {
          failures = 0;
          subscriber.next({ type: 'update', analysis });
          if (isFinal(analysis.status)) {
            subscriber.complete();
          } else {
            schedule();
          }
        },
        error: (error: unknown) => {
          const problem = readApiError(error);
          if (problem.kind === 'api') {
            subscriber.next({ type: 'fatal', problem });
            subscriber.complete();
            return;
          }
          failures++;
          subscriber.next({ type: 'error', problem, failures });
          if (failures >= options.maxFailures) {
            subscriber.next({ type: 'stopped', reason: 'failures' });
            subscriber.complete();
          } else {
            schedule();
          }
        },
      });
    };

    tick();
    return () => {
      clearTimeout(timer);
      request?.unsubscribe();
    };
  });
}
