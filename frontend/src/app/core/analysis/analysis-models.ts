/** Estado do job de análise (T1.10). */
export type AnalysisStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED';

/** Nível de atenção estimado (RF09). */
export type AttentionLevel = 'LOW' | 'MODERATE' | 'HIGH' | 'INSUFFICIENT';

export type FailureCode = 'WORKER_ERROR' | 'INVALID_OUTPUT' | 'TIMEOUT' | 'MODEL_UNAVAILABLE' | 'LEASE_EXPIRED';

/** Janelas aceitas pela API. */
export type WindowDays = 7 | 14 | 30;

export interface Indicator {
  id: string;
  value: number;
}

export interface Evidence {
  indicator: string;
  value: number;
  sourceId: string;
}

export interface AnalysisResult {
  level: AttentionLevel;
  justification: string;
  evidence: Evidence[];
  limitations: string[];
  recommendations: string[];
  generatedAt: string;
  model: string;
  promptVersion: string;
}

export interface AnalysisFailure {
  code: FailureCode;
  message: string;
}

/** `AnalysisResponse` (`GET /api/analyses/{id}`). */
export interface Analysis {
  id: string;
  region: { id: string; name: string };
  windowDays: WindowDays;
  windowStart: string;
  windowEnd: string;
  status: AnalysisStatus;
  attempts: number;
  requestedAt: string;
  completedAt: string | null;
  indicators: Indicator[] | null;
  result: AnalysisResult | null;
  failure: AnalysisFailure | null;
}
