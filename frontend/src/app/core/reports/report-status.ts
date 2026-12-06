/** Status de uma denúncia (ADR 0003), igual ao enum `ReportStatus` da API. */
export type ReportStatus = 'REGISTERED' | 'UNDER_REVIEW' | 'IN_PROGRESS' | 'RESOLVED' | 'DISMISSED';

/** Todos os status, na ordem do fluxo de atendimento. */
export const REPORT_STATUSES: readonly ReportStatus[] = ['REGISTERED', 'UNDER_REVIEW', 'IN_PROGRESS', 'RESOLVED', 'DISMISSED'];

/** Rótulos mostrados na tela, conforme o glossário. */
export const STATUS_LABELS: Readonly<Record<ReportStatus, string>> = {
  REGISTERED: 'Registrada',
  UNDER_REVIEW: 'Em análise',
  IN_PROGRESS: 'Em atendimento',
  RESOLVED: 'Resolvida',
  DISMISSED: 'Não procedente',
};

/**
 * Destinos permitidos pela máquina de status do ADR 0003. Repete a regra do backend só para montar o
 * formulário; a autoridade continua sendo a API, que responde 409 `INVALID_STATUS_TRANSITION`.
 */
const TRANSITIONS: Readonly<Record<ReportStatus, readonly ReportStatus[]>> = {
  REGISTERED: ['UNDER_REVIEW'],
  UNDER_REVIEW: ['IN_PROGRESS', 'DISMISSED'],
  IN_PROGRESS: ['RESOLVED', 'DISMISSED'],
  RESOLVED: [],
  DISMISSED: [],
};

/** Status para os quais a denúncia pode ir a partir de `status`; vazio nos estados finais. */
export function allowedTransitions(status: ReportStatus): readonly ReportStatus[] {
  return TRANSITIONS[status];
}

/** Confere se o texto é um status conhecido (sensível a maiúsculas, como a API). */
export function isReportStatus(value: string | null | undefined): value is ReportStatus {
  return typeof value === 'string' && (REPORT_STATUSES as readonly string[]).includes(value);
}
