import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NETWORK_MESSAGE } from '../../core/api/api-error';
import { AgentReport, StatusHistoryEntry } from '../../core/reports/report-models';
import { formatDateTime } from '../../shared/date-time';
import { API, PanelTest, REPORT_ID, agentReport, apiError, historyEntry, startPanel, text, texts } from '../../testing/panel-testing';

const DETAIL = `${API}/api/reports/${REPORT_ID}`;
const HISTORY = `${DETAIL}/history`;
const PHOTO = `${DETAIL}/photo`;

async function openDetail(
  report: AgentReport = agentReport(),
  history: StatusHistoryEntry[] = [],
  url = `/panel/reports/${REPORT_ID}`,
): Promise<PanelTest> {
  const test = await startPanel();
  await test.harness.navigateByUrl(url);
  test.http.expectOne(DETAIL).flush(report);
  test.http.expectOne(HISTORY).flush(history);
  await test.stable();
  test.http.expectOne(PHOTO).flush(new Blob(['png'], { type: 'image/png' }));
  await test.stable();
  return test;
}

describe('ReportDetailPage', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:photo-1');
    URL.revokeObjectURL = vi.fn();
  });

  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf07_14_detailShowsTheReport', async () => {
    const report = agentReport({
      status: 'UNDER_REVIEW',
      description: 'Pneus com água.\nAo lado da escola. <script>alert(1)</script>',
      updatedAt: '2026-12-06T09:30:00Z',
      version: 1,
    });
    const test = await openDetail(report, [], `/panel/reports/${REPORT_ID}?status=UNDER_REVIEW&page=2`);
    const root = test.root();
    const created = formatDateTime('2026-12-05T13:00:00Z');

    expect(text(root, 'h1')).toBe(`Denúncia de ${created}`);
    expect(test.title.getTitle()).toBe(`Denúncia de ${created} | Denguard`);
    expect(texts(root, 'dl.facts dt')).toEqual(['Status', 'Região', 'Descrição', 'Coordenadas', 'Registrada em', 'Atualizada em']);
    expect(texts(root, 'dl.facts dd')).toEqual([
      'Em análise',
      'Americana',
      'Pneus com água. Ao lado da escola. <script>alert(1)</script>',
      '-22.739123, -47.331456',
      created,
      formatDateTime('2026-12-06T09:30:00Z'),
    ]);
    expect(root.querySelector('dl.facts script')).toBeNull();
    expect(root.querySelector('a.back')?.getAttribute('href')).toBe('/panel/reports?status=UNDER_REVIEW&page=2');
    expect(text(root, 'a.back')).toBe('Voltar para a fila');
  });

  it('scn_rf07_14_unknownOrInvalidIdShowsNotFound', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl(`/panel/reports/${REPORT_ID}`);
    const notFound = apiError(404, 'REPORT_NOT_FOUND', 'Denúncia não encontrada.');
    test.http.expectOne(DETAIL).flush(notFound.body, notFound.init);
    test.http.expectOne(HISTORY).flush(notFound.body, notFound.init);
    await test.stable();

    expect(text(test.root(), '.not-found')).toContain('Denúncia não encontrada.');
    expect(test.root().querySelector('.not-found a')?.getAttribute('href')).toBe('/panel/reports');
    expect(test.root().querySelector('form')).toBeNull();

    await test.harness.navigateByUrl('/panel/reports/abc');
    const malformed = apiError(400, 'MALFORMED_REQUEST', 'Requisição malformada.');
    test.http.expectOne(`${API}/api/reports/abc`).flush(malformed.body, malformed.init);
    test.http.expectOne(`${API}/api/reports/abc/history`).flush(malformed.body, malformed.init);
    await test.stable();
    expect(text(test.root(), '.not-found')).toContain('Denúncia não encontrada.');
  });

  it('scn_rf07_14_networkFailureShowsTheMessage', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl(`/panel/reports/${REPORT_ID}`);
    test.http.expectOne(DETAIL).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    test.http.expectOne(HISTORY).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();

    expect(text(test.root(), '[role=alert]')).toBe(NETWORK_MESSAGE);
  });

  it('scn_rf07_15_photoIsShownFromABlobAndRevokedOnLeave', async () => {
    const test = await openDetail();
    const img = test.root().querySelector('figure img') as HTMLImageElement;

    expect(img.getAttribute('src')).toBe('blob:photo-1');
    expect(img.getAttribute('alt')).toBe('Foto enviada pelo cidadão');
    expect(URL.createObjectURL).toHaveBeenCalledTimes(1);

    await test.harness.navigateByUrl('/panel/reports');
    test.http.expectOne(`${API}/api/agent/reports?page=0&size=20`).flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 });
    await test.stable();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:photo-1');
  });

  it('scn_rf07_15_photoFailureKeepsTheDetail', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl(`/panel/reports/${REPORT_ID}`);
    test.http.expectOne(DETAIL).flush(agentReport());
    test.http.expectOne(HISTORY).flush([]);
    await test.stable();
    test.http.expectOne(PHOTO).flush(new Blob(['x']), { status: 500, statusText: 'Server Error' });
    await test.stable();

    expect(text(test.root(), '.photo-error')).toBe('Não foi possível carregar a foto.');
    expect(test.root().querySelector('figure img')).toBeNull();
    expect(texts(test.root(), 'dl.facts dd')[1]).toBe('Americana');
  });

  it('scn_rf15_3_historyIsChronologicalWithoutResponsible', async () => {
    const history = [
      historyEntry(),
      historyEntry({
        previousStatus: 'UNDER_REVIEW',
        newStatus: 'IN_PROGRESS',
        note: 'Equipe no local.',
        createdAt: '2026-12-07T10:00:00Z',
      }),
    ];
    const test = await openDetail(agentReport({ status: 'IN_PROGRESS', version: 2 }), history);
    const items = test.root().querySelectorAll('ol.history li');

    expect(text(test.root(), 'section.history-section h2')).toBe('Histórico');
    expect(items).toHaveLength(2);
    expect(text(items[0], 'time')).toBe(formatDateTime('2026-12-06T09:30:00Z'));
    expect(text(items[0], '.transition')).toBe('Registrada → Em análise');
    expect(text(items[0], '.note')).toBe('Equipe agendada para vistoria.');
    expect(text(items[1], '.transition')).toBe('Em análise → Em atendimento');
    expect(test.root().querySelector('ol.history')?.textContent).not.toContain('1111');
  });

  it('scn_rf15_3_emptyHistoryShowsAMessage', async () => {
    const test = await openDetail();

    expect(text(test.root(), '.history-empty')).toBe('Nenhuma mudança de status ainda.');
  });

  it('scn_rf15_3_historyFailureKeepsTheDetail', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl(`/panel/reports/${REPORT_ID}`);
    test.http.expectOne(DETAIL).flush(agentReport());
    test.http.expectOne(HISTORY).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();
    test.http.expectOne(PHOTO).flush(new Blob(['png'], { type: 'image/png' }));
    await test.stable();

    expect(text(test.root(), '.history-error')).toBe(NETWORK_MESSAGE);
    expect(texts(test.root(), 'dl.facts dd')[1]).toBe('Americana');
  });

  it('scn_rnf12_2_detailFocusesTheTitle', async () => {
    const test = await openDetail();
    const h1 = test.root().querySelector('h1') as HTMLElement;

    expect(h1.getAttribute('tabindex')).toBe('-1');
    expect(document.activeElement).toBe(h1);
    expect(text(test.root(), 'dl.facts .status')).toBe('Registrada');
  });
});
