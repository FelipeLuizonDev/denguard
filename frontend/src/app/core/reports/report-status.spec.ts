import { REPORT_STATUSES, ReportStatus, STATUS_LABELS, allowedTransitions, isReportStatus } from './report-status';

/** Mesma tabela do ADR 0003 usada no backend (SCN-RF07-3). */
const ALLOWED: Record<ReportStatus, ReportStatus[]> = {
  REGISTERED: ['UNDER_REVIEW'],
  UNDER_REVIEW: ['IN_PROGRESS', 'DISMISSED'],
  IN_PROGRESS: ['RESOLVED', 'DISMISSED'],
  RESOLVED: [],
  DISMISSED: [],
};

describe('report-status', () => {
  it('scn_rf07_16_allowedTransitionsMatchAdr0003', () => {
    expect(REPORT_STATUSES).toEqual(['REGISTERED', 'UNDER_REVIEW', 'IN_PROGRESS', 'RESOLVED', 'DISMISSED']);
    for (const from of REPORT_STATUSES) {
      for (const to of REPORT_STATUSES) {
        expect(allowedTransitions(from).includes(to), `${from} -> ${to}`).toBe(ALLOWED[from].includes(to));
      }
    }
  });

  it('scn_rf07_16_finalStatesAllowNothing', () => {
    expect(allowedTransitions('RESOLVED')).toEqual([]);
    expect(allowedTransitions('DISMISSED')).toEqual([]);
  });

  it('scn_rf07_11_labelsFollowTheGlossary', () => {
    expect(STATUS_LABELS).toEqual({
      REGISTERED: 'Registrada',
      UNDER_REVIEW: 'Em análise',
      IN_PROGRESS: 'Em atendimento',
      RESOLVED: 'Resolvida',
      DISMISSED: 'Não procedente',
    });
  });

  it('scn_rf07_12_recognizesOnlyKnownStatuses', () => {
    expect(isReportStatus('UNDER_REVIEW')).toBe(true);
    expect(isReportStatus('FOO')).toBe(false);
    expect(isReportStatus('under_review')).toBe(false);
    expect(isReportStatus(null)).toBe(false);
  });
});
