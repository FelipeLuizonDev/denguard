import { AnalysisStatus, AttentionLevel, FailureCode, WindowDays } from './analysis-models';

/** Rótulos dos estados do job, conforme o glossário. */
export const ANALYSIS_STATUS_LABELS: Readonly<Record<AnalysisStatus, string>> = {
  PENDING: 'Na fila',
  RUNNING: 'Em execução',
  COMPLETED: 'Concluída',
  FAILED: 'Falhou',
};

/** Rótulos do nível de atenção. `INSUFFICIENT` nunca é mostrado como risco baixo. */
export const LEVEL_LABELS: Readonly<Record<AttentionLevel, string>> = {
  LOW: 'Baixo',
  MODERATE: 'Moderado',
  HIGH: 'Alto',
  INSUFFICIENT: 'Dados insuficientes',
};

export const FAILURE_LABELS: Readonly<Record<FailureCode, string>> = {
  WORKER_ERROR: 'Erro no serviço de análise',
  INVALID_OUTPUT: 'Resposta do modelo fora do formato',
  TIMEOUT: 'Tempo esgotado',
  MODEL_UNAVAILABLE: 'Modelo indisponível',
  LEASE_EXPIRED: 'O serviço de análise parou de responder',
};

export const WINDOW_OPTIONS: readonly WindowDays[] = [7, 14, 30];

/** Aviso fixo sobre o que a análise é e o que não é (RF09). */
export const ANALYSIS_DISCLAIMER =
  'Classificação experimental baseada nas denúncias registradas. Não é previsão epidemiológica nem substitui a vigilância em saúde. Ausência de denúncias não significa ausência de risco.';

const INDICATOR_LABELS: Readonly<Record<string, string>> = {
  'current.total': 'Denúncias na janela',
  'current.registered': 'Na janela, ainda registradas',
  'current.underReview': 'Na janela, em análise',
  'current.inProgress': 'Na janela, em atendimento',
  'current.resolved': 'Na janela, resolvidas',
  'current.dismissed': 'Na janela, não procedentes',
  'previous.total': 'Denúncias na janela anterior',
  'change.absolute': 'Diferença em relação à janela anterior',
  'change.percent': 'Variação em relação à janela anterior (%)',
  'current.pendingShare': 'Parte ainda não finalizada na janela',
  'current.dismissedShare': 'Parte não procedente entre as finalizadas',
  'open.now': 'Denúncias em aberto na região (qualquer data)',
  'open.oldestDays': 'Dias da denúncia em aberto mais antiga',
};

const integer = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });
const oneDecimal = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
const general = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 });

export function isFinal(status: AnalysisStatus): boolean {
  return status === 'COMPLETED' || status === 'FAILED';
}

/** Rótulo do indicador; um `id` desconhecido aparece como veio. */
export function indicatorLabel(id: string): string {
  return INDICATOR_LABELS[id] ?? id;
}

/** Valor formatado em português: inteiros sem casas, variação com 1 casa e %, proporções (0 a 1) em %. */
export function formatIndicatorValue(id: string, value: number): string {
  if (id === 'change.percent') {
    return `${oneDecimal.format(value)}%`;
  }
  if (id.endsWith('Share')) {
    return `${integer.format(value * 100)}%`;
  }
  if (id in INDICATOR_LABELS) {
    return integer.format(value);
  }
  return general.format(value);
}
