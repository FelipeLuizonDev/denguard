import { Analysis } from '../core/analysis/analysis-models';
import { Region } from '../core/map/map-models';
import { API } from './panel-testing';

/** Apoio dos testes de análise: regiões e jobs fictícios. */
export const REGIONS_URL = `${API}/api/public/regions`;
export const ANALYSES_URL = `${API}/api/analyses`;
export const JOB_ID = 'b7a1c2d3-0000-4000-8000-000000000001';
export const JOB_URL = `${ANALYSES_URL}/${JOB_ID}`;

export const NORTH: Region = { id: 'n', name: 'Americana Norte', bounds: { latMin: -22.735, latMax: -22.67, lonMin: -47.4, lonMax: -47.24 } };
export const SOUTH: Region = { id: 's', name: 'Americana Sul', bounds: { latMin: -22.8, latMax: -22.735, lonMin: -47.4, lonMax: -47.24 } };

/** Job fictício na fila. */
export function analysis(overrides: Partial<Analysis> = {}): Analysis {
  return {
    id: JOB_ID,
    region: { id: SOUTH.id, name: SOUTH.name },
    windowDays: 30,
    windowStart: '2026-11-05T15:00:00Z',
    windowEnd: '2026-12-05T15:00:00Z',
    status: 'PENDING',
    attempts: 0,
    requestedAt: '2026-12-05T15:00:00Z',
    completedAt: null,
    indicators: null,
    result: null,
    failure: null,
    ...overrides,
  };
}

/** Job concluído com resultado completo. */
export function completed(overrides: Partial<Analysis> = {}): Analysis {
  return analysis({
    status: 'COMPLETED',
    attempts: 1,
    completedAt: '2026-12-05T15:01:00Z',
    indicators: [
      { id: 'current.total', value: 12 },
      { id: 'change.percent', value: 12.5 },
      { id: 'current.pendingShare', value: 0.67 },
    ],
    result: {
      level: 'MODERATE',
      justification: 'Crescimento de denúncias na janela.\n<b>Atenção</b> às pendências.',
      evidence: [
        { indicator: 'current.total', value: 12, sourceId: 'current.total' },
        { indicator: 'change.percent', value: 12.5, sourceId: 'change.percent' },
      ],
      limitations: ['Poucas denúncias para uma conclusão firme.'],
      recommendations: ['Priorizar vistorias nas denúncias pendentes.'],
      generatedAt: '2026-12-05T15:01:00Z',
      model: 'qwen3:4b-instruct',
      promptVersion: 'region-analysis-v1',
    },
    ...overrides,
  });
}

/** Espera timers reais curtos (o acompanhamento usa intervalos de milissegundos nos testes). */
export function wait(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}
