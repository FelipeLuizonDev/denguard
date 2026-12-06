import {
  ANALYSIS_STATUS_LABELS,
  FAILURE_LABELS,
  LEVEL_LABELS,
  WINDOW_OPTIONS,
  formatIndicatorValue,
  indicatorLabel,
  isFinal,
} from './analysis-labels';

describe('analysis-labels', () => {
  it('scn_rf09_44_labelsFollowTheGlossary', () => {
    expect(ANALYSIS_STATUS_LABELS).toEqual({
      PENDING: 'Na fila',
      RUNNING: 'Em execução',
      COMPLETED: 'Concluída',
      FAILED: 'Falhou',
    });
    expect(LEVEL_LABELS).toEqual({ LOW: 'Baixo', MODERATE: 'Moderado', HIGH: 'Alto', INSUFFICIENT: 'Dados insuficientes' });
    expect(FAILURE_LABELS).toEqual({
      WORKER_ERROR: 'Erro no serviço de análise',
      INVALID_OUTPUT: 'Resposta do modelo fora do formato',
      TIMEOUT: 'Tempo esgotado',
      MODEL_UNAVAILABLE: 'Modelo indisponível',
      LEASE_EXPIRED: 'O serviço de análise parou de responder',
    });
    expect(WINDOW_OPTIONS).toEqual([7, 14, 30]);
  });

  it('scn_rf09_42_onlyCompletedAndFailedAreFinal', () => {
    expect(isFinal('PENDING')).toBe(false);
    expect(isFinal('RUNNING')).toBe(false);
    expect(isFinal('COMPLETED')).toBe(true);
    expect(isFinal('FAILED')).toBe(true);
  });

  it('scn_rf09_44_indicatorsHavePortugueseLabels', () => {
    const ids = [
      'current.total',
      'current.registered',
      'current.underReview',
      'current.inProgress',
      'current.resolved',
      'current.dismissed',
      'previous.total',
      'change.absolute',
      'change.percent',
      'current.pendingShare',
      'current.dismissedShare',
      'open.now',
      'open.oldestDays',
    ];
    for (const id of ids) {
      expect(indicatorLabel(id), id).not.toBe(id);
    }
    expect(indicatorLabel('current.total')).toBe('Denúncias na janela');
    expect(indicatorLabel('change.percent')).toBe('Variação em relação à janela anterior (%)');
    expect(indicatorLabel('future.unknown')).toBe('future.unknown');
  });

  it('scn_rf09_44_indicatorValuesAreFormattedInPortuguese', () => {
    expect(formatIndicatorValue('current.total', 12)).toBe('12');
    expect(formatIndicatorValue('change.absolute', -3)).toBe('-3');
    expect(formatIndicatorValue('change.percent', 33.3)).toBe('33,3%');
    expect(formatIndicatorValue('change.percent', -50)).toBe('-50,0%');
    expect(formatIndicatorValue('current.pendingShare', 0.67)).toBe('67%');
    expect(formatIndicatorValue('current.dismissedShare', 1)).toBe('100%');
    expect(formatIndicatorValue('open.oldestDays', 9)).toBe('9');
    expect(formatIndicatorValue('future.unknown', 1.25)).toBe('1,25');
  });
});
