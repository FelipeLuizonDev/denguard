import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { NETWORK_MESSAGE, SERVER_MESSAGE } from '../../core/api/api-error';
import { formatDateTime } from '../../shared/date-time';
import { API, PanelTest, agentReport, page, startPanel, text, texts } from '../../testing/panel-testing';

const QUEUE = `${API}/api/agent/reports`;

async function open(url: string): Promise<PanelTest> {
  const test = await startPanel();
  await test.harness.navigateByUrl(url);
  return test;
}

async function flushQueue(test: PanelTest, url: string, body: object): Promise<void> {
  test.http.expectOne(url).flush(body);
  await test.stable();
}

async function chooseStatus(test: PanelTest, value: string): Promise<void> {
  const select = test.root().querySelector('#status-filter') as HTMLSelectElement;
  select.value = value;
  select.dispatchEvent(new Event('change'));
  await test.stable();
}

function button(test: PanelTest, label: string): HTMLButtonElement {
  return Array.from(test.root().querySelectorAll('button')).find((b) => b.textContent?.trim() === label) as HTMLButtonElement;
}

describe('ReportListPage', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf07_11_queueShowsTheFirstPage', async () => {
    const test = await open('/panel/reports');
    const root = test.root();
    expect(text(root, '[aria-live=polite]')).toBe('Carregando denúncias…');

    const long = `${'Água parada em vasos e pneus. '.repeat(4)}fim`;
    await flushQueue(
      test,
      `${QUEUE}?page=0&size=20`,
      page([agentReport(), agentReport({ id: 'b', status: 'UNDER_REVIEW', description: long })], { totalItems: 25, totalPages: 2 }),
    );

    expect(test.title.getTitle()).toBe('Denúncias | Denguard');
    expect(text(root, 'h1')).toBe('Denúncias');
    const rows = root.querySelectorAll('tbody tr');
    expect(rows).toHaveLength(2);
    expect(texts(rows[0], 'td')).toEqual([
      formatDateTime('2026-12-05T13:00:00Z'),
      'Americana',
      'Registrada',
      'Pneus com água parada no terreno ao lado da escola.',
      'Abrir',
    ]);
    expect(texts(rows[1], 'td')[2]).toBe('Em análise');
    expect(Array.from(texts(rows[1], 'td')[3])).toHaveLength(81);
    expect(texts(rows[1], 'td')[3].endsWith('…')).toBe(true);
    expect(text(root, '.pagination')).toContain('Página 1 de 2');
    expect(text(root, '[aria-live=polite]')).toBe('25 denúncias encontradas.');
    expect(button(test, 'Anterior').disabled).toBe(true);
    expect(button(test, 'Próxima').disabled).toBe(false);
  });

  it('scn_rf07_11_dateIsBrazilianFormat', () => {
    expect(formatDateTime('2026-12-05T13:00:00Z')).toMatch(/^\d{2}\/\d{2}\/\d{4} \d{2}:\d{2}$/);
  });

  it('scn_rf07_12_filterAndPageGoToTheUrlAndTheApi', async () => {
    const test = await open('/panel/reports');
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([agentReport()], { totalItems: 30, totalPages: 2 }));

    await chooseStatus(test, 'UNDER_REVIEW');
    expect(test.router.url).toBe('/panel/reports?status=UNDER_REVIEW');
    await flushQueue(test, `${QUEUE}?status=UNDER_REVIEW&page=0&size=20`, page([agentReport()], { totalItems: 30, totalPages: 2 }));

    button(test, 'Próxima').click();
    await test.stable();
    expect(test.router.url).toBe('/panel/reports?status=UNDER_REVIEW&page=1');
    await flushQueue(
      test,
      `${QUEUE}?status=UNDER_REVIEW&page=1&size=20`,
      page([agentReport()], { page: 1, totalItems: 30, totalPages: 2 }),
    );
    expect(text(test.root(), '.pagination')).toContain('Página 2 de 2');
    expect(button(test, 'Próxima').disabled).toBe(true);

    await chooseStatus(test, '');
    expect(test.router.url).toBe('/panel/reports');
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([agentReport()]));
  });

  it('scn_rf07_12_reloadKeepsFilterAndPage', async () => {
    const test = await open('/panel/reports?status=IN_PROGRESS&page=1');
    await flushQueue(test, `${QUEUE}?status=IN_PROGRESS&page=1&size=20`, page([agentReport()], { page: 1, totalItems: 21, totalPages: 2 }));

    expect((test.root().querySelector('#status-filter') as HTMLSelectElement).value).toBe('IN_PROGRESS');
    const link = test.root().querySelector('tbody a') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe(`/panel/reports/${agentReport().id}?status=IN_PROGRESS&page=1`);
  });

  it('scn_rf07_12_invalidUrlFallsBackWithoutCallingTheApiWithIt', async () => {
    const test = await open('/panel/reports?status=FOO&page=-1');
    await test.stable();

    expect(test.router.url).toBe('/panel/reports');
    expect(test.http.match((r) => r.urlWithParams.includes('FOO') || r.urlWithParams.includes('page=-1'))).toHaveLength(0);
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([]));
  });

  it('scn_rf07_13_emptyQueueShowsAMessage', async () => {
    const test = await open('/panel/reports');
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([]));
    expect(text(test.root(), '.empty')).toBe('Nenhuma denúncia registrada.');
    expect(test.root().querySelector('table')).toBeNull();
    expect(text(test.root(), '[aria-live=polite]')).toBe('0 denúncias encontradas.');

    await chooseStatus(test, 'RESOLVED');
    await flushQueue(test, `${QUEUE}?status=RESOLVED&page=0&size=20`, page([]));
    expect(text(test.root(), '.empty')).toBe('Nenhuma denúncia com este status.');
  });

  it('scn_rf07_13_pageBeyondTheLastGoesToTheLast', async () => {
    const test = await open('/panel/reports?page=5');
    await flushQueue(test, `${QUEUE}?page=5&size=20`, page([], { page: 5, totalItems: 25, totalPages: 2 }));

    expect(test.router.url).toBe('/panel/reports?page=1');
    await flushQueue(test, `${QUEUE}?page=1&size=20`, page([agentReport()], { page: 1, totalItems: 25, totalPages: 2 }));
    expect(test.root().querySelectorAll('tbody tr')).toHaveLength(1);
    expect(text(test.root(), '[aria-live=polite]')).toBe('25 denúncias encontradas.');
  });

  it('scn_rf07_13_pageBeyondAnEmptyQueueGoesToTheFirst', async () => {
    const test = await open('/panel/reports?page=3');
    await flushQueue(test, `${QUEUE}?page=3&size=20`, page([], { page: 3 }));

    expect(test.router.url).toBe('/panel/reports');
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([]));
  });

  it('scn_rf07_13_networkAndServerErrors', async () => {
    const test = await open('/panel/reports');
    test.http.expectOne(`${QUEUE}?page=0&size=20`).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();
    expect(text(test.root(), '[role=alert]')).toBe(NETWORK_MESSAGE);

    await chooseStatus(test, 'REGISTERED');
    test.http
      .expectOne(`${QUEUE}?status=REGISTERED&page=0&size=20`)
      .flush(
        { status: 500, code: 'INTERNAL_ERROR', message: 'x', requestId: 'req-9' },
        { status: 500, statusText: 'Server Error' },
      );
    await test.stable();
    expect(text(test.root(), '[role=alert]')).toContain(SERVER_MESSAGE);
    expect(text(test.root(), '[role=alert]')).toContain('Código para suporte: req-9');
    expect(test.root().querySelector('table')).toBeNull();
  });

  it('scn_rnf12_2_queueIsAccessible', async () => {
    const test = await open('/panel/reports');
    await flushQueue(test, `${QUEUE}?page=0&size=20`, page([agentReport()]));
    const root = test.root();

    expect(text(root, 'label[for=status-filter]')).toBe('Status');
    expect(texts(root, '#status-filter option')).toEqual([
      'Todos',
      'Registrada',
      'Em análise',
      'Em atendimento',
      'Resolvida',
      'Não procedente',
    ]);
    expect(text(root, 'table caption')).toContain('das mais antigas para as mais novas');
    const headers = Array.from(root.querySelectorAll('thead th'));
    expect(headers.map((th) => th.getAttribute('scope'))).toEqual(['col', 'col', 'col', 'col', 'col']);
    expect(root.querySelector('tbody a')?.getAttribute('aria-label')).toBe(
      `Abrir denúncia de ${formatDateTime('2026-12-05T13:00:00Z')}`,
    );
    expect(root.querySelector('nav.pagination')?.getAttribute('aria-label')).toBe('Paginação');
  });
});
