import { HttpErrorResponse } from '@angular/common/http';
import { Observable, Subject } from 'rxjs';
import { Analysis, AnalysisStatus } from './analysis-models';
import { TrackEvent, trackAnalysis } from './track-analysis';

function analysis(status: AnalysisStatus): Analysis {
  return {
    id: 'job-1',
    region: { id: 'r', name: 'Americana' },
    windowDays: 30,
    windowStart: '2026-11-06T12:00:00Z',
    windowEnd: '2026-12-06T12:00:00Z',
    status,
    attempts: status === 'PENDING' ? 0 : 1,
    requestedAt: '2026-12-06T12:00:00Z',
    completedAt: null,
    indicators: null,
    result: null,
    failure: null,
  };
}

const networkError = () => new HttpErrorResponse({ status: 0, statusText: '' });

/** Fonte controlada: cada chamada a `load` abre uma resposta pendente, respondida pelo teste. */
function controlledLoad() {
  const pending: Subject<Analysis>[] = [];
  let calls = 0;
  const load = (): Observable<Analysis> => {
    calls++;
    const subject = new Subject<Analysis>();
    pending.push(subject);
    return subject;
  };
  const respond = (value: Analysis | HttpErrorResponse) => {
    const subject = pending.shift();
    if (!subject) {
      throw new Error('nenhuma requisição pendente');
    }
    if (value instanceof HttpErrorResponse) {
      subject.error(value);
    } else {
      subject.next(value);
      subject.complete();
    }
  };
  return { load, respond, calls: () => calls, open: () => pending.length };
}

describe('trackAnalysis', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('scn_rf09_42_pollsEveryThreeSecondsUntilFinal', () => {
    const source = controlledLoad();
    const events: TrackEvent[] = [];
    let completed = false;

    trackAnalysis(source.load).subscribe({ next: (e) => events.push(e), complete: () => (completed = true) });
    expect(source.calls()).toBe(1);
    source.respond(analysis('PENDING'));

    vi.advanceTimersByTime(2_999);
    expect(source.calls()).toBe(1);
    vi.advanceTimersByTime(1);
    expect(source.calls()).toBe(2);

    vi.advanceTimersByTime(10_000);
    expect(source.calls()).toBe(2);
    expect(source.open()).toBe(1);
    source.respond(analysis('RUNNING'));

    vi.advanceTimersByTime(3_000);
    source.respond(analysis('COMPLETED'));
    vi.advanceTimersByTime(30_000);

    expect(source.calls()).toBe(3);
    expect(completed).toBe(true);
    expect(events.map((e) => (e.type === 'update' ? e.analysis.status : e.type))).toEqual(['PENDING', 'RUNNING', 'COMPLETED']);
  });

  it('scn_rf09_43_unsubscribeStopsPolling', () => {
    const source = controlledLoad();

    const subscription = trackAnalysis(source.load).subscribe();
    source.respond(analysis('PENDING'));
    subscription.unsubscribe();
    vi.advanceTimersByTime(60_000);

    expect(source.calls()).toBe(1);
  });

  it('scn_rf09_43_stopsAfterTenMinutesWithoutAFinalState', () => {
    const source = controlledLoad();
    const events: TrackEvent[] = [];

    trackAnalysis(source.load).subscribe((e) => events.push(e));
    source.respond(analysis('RUNNING'));
    for (let i = 0; i < 300 && source.open() === 0; i++) {
      vi.advanceTimersByTime(3_000);
      if (source.open() > 0) {
        source.respond(analysis('RUNNING'));
      }
    }

    expect(events.at(-1)).toEqual({ type: 'stopped', reason: 'timeout' });
    const calls = source.calls();
    vi.advanceTimersByTime(60_000);
    expect(source.calls()).toBe(calls);
    expect(calls).toBeGreaterThanOrEqual(200);
    expect(calls).toBeLessThanOrEqual(202);
  });

  it('scn_rf09_43_threeNetworkFailuresInARowStop', () => {
    const source = controlledLoad();
    const events: TrackEvent[] = [];

    trackAnalysis(source.load).subscribe((e) => events.push(e));
    source.respond(networkError());
    vi.advanceTimersByTime(3_000);
    source.respond(networkError());
    vi.advanceTimersByTime(3_000);
    source.respond(networkError());
    vi.advanceTimersByTime(30_000);

    expect(source.calls()).toBe(3);
    expect(events.map((e) => e.type)).toEqual(['error', 'error', 'error', 'stopped']);
    expect(events.at(-1)).toEqual({ type: 'stopped', reason: 'failures' });
  });

  it('scn_rf09_43_isolatedFailureDoesNotStop', () => {
    const source = controlledLoad();
    const events: TrackEvent[] = [];

    trackAnalysis(source.load).subscribe((e) => events.push(e));
    source.respond(networkError());
    vi.advanceTimersByTime(3_000);
    source.respond(analysis('RUNNING'));
    vi.advanceTimersByTime(3_000);
    source.respond(networkError());
    vi.advanceTimersByTime(3_000);
    source.respond(networkError());
    vi.advanceTimersByTime(3_000);
    source.respond(analysis('COMPLETED'));

    expect(events.map((e) => (e.type === 'error' ? `error${e.failures}` : e.type))).toEqual([
      'error1',
      'update',
      'error1',
      'error2',
      'update',
    ]);
  });

  it('scn_rf09_45_clientErrorStopsAtOnce', () => {
    const source = controlledLoad();
    const events: TrackEvent[] = [];

    trackAnalysis(source.load).subscribe((e) => events.push(e));
    source.respond(
      new HttpErrorResponse({
        status: 404,
        error: { status: 404, code: 'ANALYSIS_NOT_FOUND', message: 'Análise não encontrada.' },
      }),
    );
    vi.advanceTimersByTime(30_000);

    expect(source.calls()).toBe(1);
    expect(events).toHaveLength(1);
    expect(events[0].type).toBe('fatal');
  });
});
