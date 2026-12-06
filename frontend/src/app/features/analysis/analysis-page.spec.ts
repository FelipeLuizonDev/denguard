import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NETWORK_MESSAGE } from '../../core/api/api-error';
import { ANALYSIS_DISCLAIMER } from '../../core/analysis/analysis-labels';
import { Analysis } from '../../core/analysis/analysis-models';
import { TRACK_OPTIONS, TrackOptions } from '../../core/analysis/track-analysis';
import { formatDateTime } from '../../shared/date-time';
import { JOB_ID, JOB_URL, REGIONS_URL, analysis, completed, wait } from '../../testing/analysis-testing';
import { PanelTest, apiError, startPanel, text, texts } from '../../testing/panel-testing';

const FAST: TrackOptions = { intervalMs: 5, maxDurationMs: 60_000, maxFailures: 3 };

async function openAnalysis(options: TrackOptions = FAST, id = JOB_ID): Promise<PanelTest> {
  const test = await startPanel('AGENT', [{ provide: TRACK_OPTIONS, useValue: options }]);
  await test.harness.navigateByUrl(`/panel/analyses/${id}`);
  await test.stable();
  return test;
}

async function respond(test: PanelTest, body: Analysis): Promise<void> {
  test.http.expectOne(JOB_URL).flush(body);
  await test.stable();
}

async function failOnce(test: PanelTest): Promise<void> {
  test.http.expectOne(JOB_URL).error(new ProgressEvent('error'), { status: 0, statusText: '' });
  await test.stable();
}

/** Espera o próximo intervalo do acompanhamento. */
async function nextTick(test: PanelTest): Promise<void> {
  await wait(20);
  await test.stable();
}

describe('AnalysisPage', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf09_42_tracksUntilTheFinalState', async () => {
    const test = await openAnalysis();
    const root = test.root();
    expect(document.activeElement).toBe(root.querySelector('h1'));

    await respond(test, analysis());
    expect(text(root, 'h1')).toBe('Análise de Americana Sul');
    expect(test.title.getTitle()).toBe('Análise de Americana Sul | Denguard');
    expect(root.querySelector('.progress')?.getAttribute('aria-live')).toBe('polite');
    expect(text(root, '.progress')).toBe('Na fila.');

    await nextTick(test);
    await respond(test, analysis({ status: 'RUNNING', attempts: 1 }));
    expect(text(root, '.progress')).toBe('Em execução, tentativa 1.');

    await nextTick(test);
    await respond(test, completed());
    expect(text(root, '.progress')).toBe('Concluída.');
    expect(document.activeElement).toBe(root.querySelector('.level'));

    await nextTick(test);
    test.http.expectNone(JOB_URL);
  });

  it('scn_rf09_43_leavingThePageStopsTracking', async () => {
    const test = await openAnalysis({ ...FAST, intervalMs: 100 });
    await respond(test, analysis());

    await test.harness.navigateByUrl('/panel/analyses/new');
    test.http.expectOne(REGIONS_URL).flush([]);
    await wait(150);
    await test.stable();

    test.http.expectNone(JOB_URL);
  });

  it('scn_rf09_43_timeoutShowsRefresh', async () => {
    const test = await openAnalysis({ ...FAST, maxDurationMs: 0 });
    const root = test.root();
    await respond(test, analysis());

    expect(text(root, '.stopped p')).toBe(
      'A análise ainda não terminou. O serviço de análise pode estar parado. Atualize a página para voltar a acompanhar.',
    );
    const refresh = root.querySelector('.stopped button') as HTMLButtonElement;
    expect(refresh.textContent?.trim()).toBe('Atualizar');

    refresh.click();
    await test.stable();
    await respond(test, completed());
    expect(root.querySelector('.stopped')).toBeNull();
    expect(text(root, '.level')).toBe('Nível de atenção estimado: Moderado');
  });

  it('scn_rf09_43_aSingleFailureKeepsTracking', async () => {
    const test = await openAnalysis();
    const root = test.root();
    await respond(test, analysis());

    await nextTick(test);
    await failOnce(test);
    expect(text(root, '[role=alert]')).toBe(NETWORK_MESSAGE);
    expect(root.querySelector('.stopped')).toBeNull();

    await nextTick(test);
    await respond(test, analysis({ status: 'RUNNING', attempts: 1 }));
    expect(text(root, '[role=alert]')).toBe('');
    await nextTick(test);
    await respond(test, completed());
  });

  it('scn_rf09_43_threeFailuresStopAndOfferRetry', async () => {
    const test = await openAnalysis();
    const root = test.root();
    await failOnce(test);
    await nextTick(test);
    await failOnce(test);
    await nextTick(test);
    await failOnce(test);
    await nextTick(test);
    test.http.expectNone(JOB_URL);

    expect(text(root, '[role=alert]')).toBe(NETWORK_MESSAGE);
    const retry = root.querySelector('.stopped button') as HTMLButtonElement;
    expect(retry.textContent?.trim()).toBe('Tentar de novo');
    retry.click();
    await test.stable();
    await respond(test, completed());
    expect(root.querySelector('.stopped')).toBeNull();
  });

  it('scn_rf09_44_completedShowsTheWholeResult', async () => {
    const test = await openAnalysis();
    const root = test.root();
    await respond(test, completed());

    expect(text(root, '.disclaimer')).toBe(ANALYSIS_DISCLAIMER);
    expect(text(root, '.level')).toBe('Nível de atenção estimado: Moderado');
    expect(root.querySelector('.level')?.getAttribute('data-level')).toBe('MODERATE');
    expect(root.querySelector('.justification')?.textContent).toBe('Crescimento de denúncias na janela.\n<b>Atenção</b> às pendências.');
    expect(root.querySelector('.justification b')).toBeNull();

    expect(text(root, 'table.evidence caption')).toBe('Evidências citadas');
    expect(texts(root, 'table.evidence thead th')).toEqual(['Indicador', 'Valor', 'Fonte']);
    const evidence = root.querySelectorAll('table.evidence tbody tr');
    expect(texts(evidence[0], 'th, td')).toEqual(['Denúncias na janela', '12', 'Denúncias na janela']);
    expect(texts(evidence[1], 'th, td')).toEqual([
      'Variação em relação à janela anterior (%)',
      '12,5%',
      'Variação em relação à janela anterior (%)',
    ]);

    expect(texts(root, 'ul.limitations li')).toEqual(['Poucas denúncias para uma conclusão firme.']);
    expect(texts(root, 'ul.recommendations li')).toEqual(['Priorizar vistorias nas denúncias pendentes.']);

    expect(texts(root, 'dl.provenance dt')).toEqual(['Região', 'Janela', 'Gerada em', 'Modelo', 'Versão do prompt']);
    expect(texts(root, 'dl.provenance dd')).toEqual([
      'Americana Sul',
      `Últimos 30 dias: ${formatDateTime('2026-11-05T15:00:00Z')} a ${formatDateTime('2026-12-05T15:00:00Z')}`,
      formatDateTime('2026-12-05T15:01:00Z'),
      'qwen3:4b-instruct',
      'region-analysis-v1',
    ]);

    expect(text(root, 'details.indicators summary')).toBe('Dados usados na análise');
    expect(Array.from(root.querySelectorAll('details.indicators tbody tr')).map((row) => texts(row, 'th, td'))).toEqual([
      ['Denúncias na janela', '12'],
      ['Variação em relação à janela anterior (%)', '12,5%'],
      ['Parte ainda não finalizada na janela', '67%'],
    ]);

    const again = root.querySelector('a.again');
    expect(again?.textContent?.trim()).toBe('Pedir nova análise desta região');
    expect(again?.getAttribute('href')).toBe('/panel/analyses/new?regionId=s&windowDays=30');
    expect(root.textContent).not.toContain('confiança');
  });

  it('scn_rf09_45_insufficientIsNeverShownAsLowRisk', async () => {
    const test = await openAnalysis();
    const base = completed();
    await respond(
      test,
      completed({ result: { ...base.result!, level: 'INSUFFICIENT', evidence: [], recommendations: [] } }),
    );
    const root = test.root();

    expect(text(root, '.level')).toBe('Nível de atenção estimado: Dados insuficientes');
    expect(root.querySelector('.level')?.getAttribute('data-level')).toBe('INSUFFICIENT');
    expect(root.querySelector('table.evidence')).toBeNull();
    expect(text(root, '.no-evidence')).toBe('Nenhuma evidência citada.');
    expect(text(root, '.no-recommendations')).toBe('Nenhuma recomendação.');
  });

  it('scn_rf09_45_failedShowsTheReasonAndOffersAgain', async () => {
    const test = await openAnalysis();
    await respond(
      test,
      analysis({ status: 'FAILED', attempts: 3, windowDays: 14, failure: { code: 'MODEL_UNAVAILABLE', message: 'Ollama não respondeu.' } }),
    );
    const root = test.root();

    expect(text(root, '.progress')).toBe('Falhou.');
    expect(texts(root, '.failure p')).toEqual(['A análise não pôde ser concluída.', 'Motivo: Modelo indisponível', 'Ollama não respondeu.']);
    const again = root.querySelector('.failure a');
    expect(again?.textContent?.trim()).toBe('Pedir de novo');
    expect(again?.getAttribute('href')).toBe('/panel/analyses/new?regionId=s&windowDays=14');
    expect(root.querySelector('.level')).toBeNull();
  });

  it('scn_rf09_45_unknownAnalysisIsNotFound', async () => {
    const test = await openAnalysis();
    const { body, init } = apiError(404, 'ANALYSIS_NOT_FOUND', 'Análise não encontrada.');
    test.http.expectOne(JOB_URL).flush(body, init);
    await test.stable();
    const root = test.root();

    expect(text(root, 'h1')).toBe('Análise não encontrada.');
    expect(test.title.getTitle()).toBe('Análise não encontrada | Denguard');
    expect(root.querySelector('a.again')?.getAttribute('href')).toBe('/panel/analyses/new');
    await nextTick(test);
    test.http.expectNone(JOB_URL);
  });
});
