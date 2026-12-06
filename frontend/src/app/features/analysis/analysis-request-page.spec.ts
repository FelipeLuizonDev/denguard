import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NETWORK_MESSAGE } from '../../core/api/api-error';
import { TRACK_OPTIONS } from '../../core/analysis/track-analysis';
import { ANALYSES_URL, JOB_URL, NORTH, REGIONS_URL, SOUTH, analysis, completed } from '../../testing/analysis-testing';
import { PanelTest, apiError, startPanel, text, texts } from '../../testing/panel-testing';

async function openForm(url = '/panel/analyses/new'): Promise<PanelTest> {
  const test = await startPanel('AGENT', [{ provide: TRACK_OPTIONS, useValue: { intervalMs: 5, maxDurationMs: 60_000, maxFailures: 3 } }]);
  await test.harness.navigateByUrl(url);
  test.http.expectOne(REGIONS_URL).flush([NORTH, SOUTH]);
  await test.stable();
  return test;
}

function select(root: HTMLElement): HTMLSelectElement {
  return root.querySelector('select#region') as HTMLSelectElement;
}

function checkedWindow(root: HTMLElement): string | undefined {
  return root.querySelector<HTMLInputElement>('input[name=windowDays]:checked')?.value;
}

function submit(root: HTMLElement): HTMLButtonElement {
  const button = root.querySelector('form button[type=submit]') as HTMLButtonElement;
  button.click();
  return button;
}

describe('AnalysisRequestPage', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf09_40_requiresARegionAndDefaultsToThirtyDays', async () => {
    const test = await openForm();
    const root = test.root();

    expect(test.title.getTitle()).toBe('Nova análise | Denguard');
    expect(text(root, 'h1')).toBe('Nova análise');
    expect(texts(select(root), 'option')).toEqual(['Escolha a região', 'Americana Norte', 'Americana Sul']);
    expect(select(root).value).toBe('');
    expect(checkedWindow(root)).toBe('30');

    submit(root);
    await test.stable();

    expect(text(root, '#region-error')).toBe('Escolha a região.');
    expect(select(root).getAttribute('aria-invalid')).toBe('true');
    expect(select(root).getAttribute('aria-describedby')).toBe('region-error');
    expect(document.activeElement).toBe(select(root));
    test.http.expectNone(ANALYSES_URL);
  });

  it('scn_rf09_40_preselectsTheRegionAndWindowFromTheUrl', async () => {
    const test = await openForm('/panel/analyses/new?regionId=s&windowDays=14');

    expect(select(test.root()).value).toBe('s');
    expect(checkedWindow(test.root())).toBe('14');
  });

  it('scn_rf09_40_ignoresUnknownRegionAndWindow', async () => {
    const test = await openForm('/panel/analyses/new?regionId=zzz&windowDays=99');

    expect(select(test.root()).value).toBe('');
    expect(checkedWindow(test.root())).toBe('30');
  });

  it('scn_rf09_41_postsAndOpensTheAnalysis', async () => {
    const test = await openForm('/panel/analyses/new?regionId=s');
    const root = test.root();
    const navigate = vi.spyOn(test.router, 'navigate');
    root.querySelector<HTMLInputElement>('#window-7')?.click();
    await test.stable();

    const button = submit(root);
    await test.stable();
    expect(button.disabled).toBe(true);
    expect(button.textContent?.trim()).toBe('Pedindo…');

    const post = test.http.expectOne(ANALYSES_URL);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ regionId: 's', windowDays: 7 });
    post.flush(analysis({ windowDays: 7, requestedAt: new Date().toISOString() }), { status: 202, statusText: 'Accepted' });
    await test.stable();

    expect(navigate).toHaveBeenCalledWith(['/panel/analyses', analysis().id], { replaceUrl: true, state: { reused: false } });
    expect(test.router.url).toBe(`/panel/analyses/${analysis().id}`);
    test.http.expectOne(JOB_URL).flush(analysis({ windowDays: 7 }));
    await test.stable();
    expect(test.root().querySelector('.reused')).toBeNull();
  });

  it('scn_rf09_41_validationErrorsGoToTheFields', async () => {
    const test = await openForm('/panel/analyses/new?regionId=s');
    const root = test.root();

    submit(root);
    const { body, init } = apiError(400, 'VALIDATION_FAILED', 'Dados inválidos.', {
      regionId: 'Região não encontrada.',
      windowDays: 'Janela deve ser 7, 14 ou 30 dias.',
    });
    test.http.expectOne(ANALYSES_URL).flush(body, init);
    await test.stable();

    expect(text(root, '#region-error')).toBe('Região não encontrada.');
    expect(text(root, '#window-error')).toBe('Janela deve ser 7, 14 ou 30 dias.');
    expect(document.activeElement).toBe(select(root));
  });

  it('scn_rf09_41_otherErrorsShowTheAlert', async () => {
    const test = await openForm('/panel/analyses/new?regionId=s');

    submit(test.root());
    test.http.expectOne(ANALYSES_URL).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();

    expect(text(test.root(), '[role=alert]')).toBe(NETWORK_MESSAGE);
    expect((test.root().querySelector('form button[type=submit]') as HTMLButtonElement).disabled).toBe(false);
  });

  it('scn_rf09_46_reusedJobShowsTheNotice', async () => {
    const test = await openForm('/panel/analyses/new?regionId=s');

    submit(test.root());
    const earlier = new Date(Date.now() - 60_000).toISOString();
    test.http.expectOne(ANALYSES_URL).flush(analysis({ status: 'RUNNING', attempts: 1, requestedAt: earlier }), { status: 202, statusText: 'Accepted' });
    await test.stable();
    test.http.expectOne(JOB_URL).flush(completed());
    await test.stable();

    expect(text(test.root(), '.reused')).toBe('Já havia uma análise desta região e janela em andamento; acompanhe-a abaixo.');
  });

  it('scn_rf09_40_regionsFailureShowsTheAlert', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl('/panel/analyses/new');
    test.http.expectOne(REGIONS_URL).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();

    expect(text(test.root(), '[role=alert]')).toBe(NETWORK_MESSAGE);
    expect(test.root().querySelector('form')).toBeNull();
  });

  it('scn_rnf12_3_windowIsAGroupOfOptions', async () => {
    const test = await openForm();
    const root = test.root();

    expect(text(root, 'fieldset legend')).toBe('Janela');
    expect(texts(root, 'fieldset label')).toEqual(['Últimos 7 dias', 'Últimos 14 dias', 'Últimos 30 dias']);
    expect(document.activeElement).toBe(root.querySelector('h1'));
  });
});
