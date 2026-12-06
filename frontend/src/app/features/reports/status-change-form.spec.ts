import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NETWORK_MESSAGE, SERVER_MESSAGE } from '../../core/api/api-error';
import { AgentReport } from '../../core/reports/report-models';
import { NOTE_WARNING, VERSION_CONFLICT_MESSAGE } from '../../core/reports/report-messages';
import { API, PanelTest, REPORT_ID, agentReport, apiError, historyEntry, startPanel, text, texts } from '../../testing/panel-testing';

const DETAIL = `${API}/api/reports/${REPORT_ID}`;
const HISTORY = `${DETAIL}/history`;
const PHOTO = `${DETAIL}/photo`;
const STATUS = `${DETAIL}/status`;

async function openDetail(report: AgentReport = agentReport()): Promise<PanelTest> {
  const test = await startPanel();
  await test.harness.navigateByUrl(`/panel/reports/${REPORT_ID}`);
  test.http.expectOne(DETAIL).flush(report);
  test.http.expectOne(HISTORY).flush([]);
  await test.stable();
  test.http.expectOne(PHOTO).flush(new Blob(['png'], { type: 'image/png' }));
  await test.stable();
  return test;
}

const options = (test: PanelTest) => texts(test.root(), 'form fieldset label');
const radio = (test: PanelTest, status: string) => test.root().querySelector(`#status-${status}`) as HTMLInputElement;
const note = (test: PanelTest) => test.root().querySelector('#note') as HTMLTextAreaElement;
const submitButton = (test: PanelTest) => test.root().querySelector('form button[type=submit]') as HTMLButtonElement;

async function choose(test: PanelTest, status: string): Promise<void> {
  radio(test, status).click();
  await test.stable();
}

async function typeNote(test: PanelTest, value: string): Promise<void> {
  note(test).value = value;
  note(test).dispatchEvent(new Event('input'));
  await test.stable();
}

async function submit(test: PanelTest): Promise<void> {
  submitButton(test).click();
  await test.stable();
}

/** Responde a recarga do detalhe e do histórico depois de um 409. */
async function flushReload(test: PanelTest, report: AgentReport): Promise<void> {
  test.http.expectOne(DETAIL).flush(report);
  test.http.expectOne(HISTORY).flush([historyEntry()]);
  await test.stable();
}

describe('StatusChangeForm', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:photo-1');
    URL.revokeObjectURL = vi.fn();
  });

  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    vi.restoreAllMocks();
    document.body.innerHTML = '';
  });

  it('scn_rf07_16_offersOnlyAllowedTransitions', async () => {
    const registered = await openDetail();
    expect(text(registered.root(), 'form legend')).toBe('Novo status');
    expect(options(registered)).toEqual(['Em análise']);
    document.body.innerHTML = '';
    TestBed.inject(HttpTestingController).verify();
    TestBed.resetTestingModule();

    const underReview = await openDetail(agentReport({ status: 'UNDER_REVIEW', version: 1 }));
    expect(options(underReview)).toEqual(['Em atendimento', 'Não procedente']);
  });

  it('scn_rf07_16_finalStatusShowsNoForm', async () => {
    const test = await openDetail(agentReport({ status: 'RESOLVED', version: 3 }));

    expect(test.root().querySelector('form')).toBeNull();
    expect(text(test.root(), '.closed')).toBe('Esta denúncia está encerrada e não muda mais de status.');
  });

  it('scn_rf07_17_invalidFormSendsNothing', async () => {
    const test = await openDetail();
    expect(text(test.root(), '#note-warning')).toBe(NOTE_WARNING);

    await submit(test);
    expect(text(test.root(), '#status-error')).toBe('Escolha o novo status.');
    expect(text(test.root(), '#note-error')).toBe('Escreva uma observação para o cidadão.');
    expect(document.activeElement).toBe(radio(test, 'UNDER_REVIEW'));

    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, '   ');
    await submit(test);
    expect(text(test.root(), '#note-error')).toBe('Escreva uma observação para o cidadão.');
    expect(document.activeElement).toBe(note(test));

    await typeNote(test, 'a'.repeat(501));
    expect(text(test.root(), '#note-count')).toBe('501 de 500');
    await submit(test);
    expect(text(test.root(), '#note-error')).toBe('A observação pode ter até 500 caracteres.');
    expect(note(test).getAttribute('aria-invalid')).toBe('true');
    expect(note(test).getAttribute('aria-describedby')).toContain('note-error');
    test.http.expectNone(STATUS);
  });

  it('scn_rf07_17_emojiCountsAsOneCharacter', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, '🦟'.repeat(500));

    expect(text(test.root(), '#note-count')).toBe('500 de 500');
    expect(text(test.root(), '.note-live')).toBe('500 de 500');
    await submit(test);
    test.http.expectOne(STATUS).flush(agentReport({ status: 'UNDER_REVIEW', version: 1 }));
    test.http.expectOne(HISTORY).flush([historyEntry()]);
    await test.stable();
  });

  it('scn_rf07_17_counterIsAnnouncedOnlyNearTheLimit', async () => {
    const test = await openDetail();
    await typeNote(test, 'a'.repeat(450));

    expect(text(test.root(), '#note-count')).toBe('450 de 500');
    expect(text(test.root(), '.note-live')).toBe('');
  });

  it('scn_rf07_18_validChangeUpdatesTheDetail', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, '  Vistoria agendada.  ');
    await submit(test);

    const request: TestRequest = test.http.expectOne(STATUS);
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ status: 'UNDER_REVIEW', note: 'Vistoria agendada.', version: 0 });
    expect(submitButton(test).disabled).toBe(true);
    expect(submitButton(test).textContent?.trim()).toBe('Salvando…');

    request.flush(agentReport({ status: 'UNDER_REVIEW', version: 1, updatedAt: '2026-12-06T09:30:00Z' }));
    test.http.expectOne(HISTORY).flush([historyEntry()]);
    await test.stable();

    expect(text(test.root(), 'dl.facts .status')).toBe('Em análise');
    expect(text(test.root(), '.confirmation')).toBe('Status alterado para Em análise.');
    expect(test.root().querySelector('.confirmation')?.getAttribute('role')).toBe('status');
    expect(document.activeElement).toBe(test.root().querySelector('.confirmation'));
    expect(texts(test.root(), 'ol.history .transition')).toEqual(['Registrada → Em análise']);
    expect(options(test)).toEqual(['Em atendimento', 'Não procedente']);
    expect(note(test).value).toBe('');
    expect(submitButton(test).textContent?.trim()).toBe('Salvar');

    await choose(test, 'IN_PROGRESS');
    await typeNote(test, 'Equipe no local.');
    await submit(test);
    expect(test.http.expectOne(STATUS).request.body).toEqual({ status: 'IN_PROGRESS', note: 'Equipe no local.', version: 1 });
  });

  it('scn_rf07_19_dismissAsksForConfirmation', async () => {
    const test = await openDetail(agentReport({ status: 'UNDER_REVIEW', version: 1 }));
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await choose(test, 'DISMISSED');
    await typeNote(test, 'Local vistoriado, sem foco.');

    await submit(test);
    expect(confirm).toHaveBeenCalledWith('Marcar como não procedente encerra a denúncia. Confirmar?');
    test.http.expectNone(STATUS);

    confirm.mockReturnValue(true);
    await submit(test);
    expect(test.http.expectOne(STATUS).request.body).toEqual({ status: 'DISMISSED', note: 'Local vistoriado, sem foco.', version: 1 });
  });

  it('scn_rf07_19_otherStatusesDoNotAsk', async () => {
    const test = await openDetail(agentReport({ status: 'UNDER_REVIEW', version: 1 }));
    const confirm = vi.spyOn(window, 'confirm');
    await choose(test, 'IN_PROGRESS');
    await typeNote(test, 'Equipe no local.');
    await submit(test);

    expect(confirm).not.toHaveBeenCalled();
    test.http.expectOne(STATUS);
  });

  it('scn_rf07_20_versionConflictReloadsAndKeepsTheNote', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, 'Vistoria agendada.');
    await submit(test);

    const conflict = apiError(409, 'VERSION_CONFLICT', 'A denúncia foi alterada por outra pessoa.');
    test.http.expectOne(STATUS).flush(conflict.body, conflict.init);
    await test.stable();
    await flushReload(test, agentReport({ status: 'UNDER_REVIEW', version: 1 }));

    expect(text(test.root(), 'form [role=alert]')).toBe(VERSION_CONFLICT_MESSAGE);
    expect(text(test.root(), 'dl.facts .status')).toBe('Em análise');
    expect(texts(test.root(), 'ol.history .transition')).toEqual(['Registrada → Em análise']);
    expect(note(test).value).toBe('Vistoria agendada.');
    expect(options(test)).toEqual(['Em atendimento', 'Não procedente']);
    expect(Array.from(test.root().querySelectorAll<HTMLInputElement>('form input[type=radio]')).some((r) => r.checked)).toBe(false);
  });

  it('scn_rf07_20_invalidTransitionShowsTheApiMessageAndReloads', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, 'Vistoria agendada.');
    await submit(test);

    const invalid = apiError(409, 'INVALID_STATUS_TRANSITION', 'Esta mudança de status não é permitida.');
    test.http.expectOne(STATUS).flush(invalid.body, invalid.init);
    await test.stable();
    await flushReload(test, agentReport({ status: 'RESOLVED', version: 3 }));

    expect(text(test.root(), '.closed')).toBe('Esta denúncia está encerrada e não muda mais de status.');
    expect(text(test.root(), '.problem')).toBe('Esta mudança de status não é permitida.');
  });

  it('scn_rf07_20_validationErrorsGoToTheFields', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, 'Texto com controle.');
    await submit(test);

    const invalid = apiError(400, 'VALIDATION_FAILED', 'Há campos inválidos.', { note: 'não pode ter caracteres de controle' });
    test.http.expectOne(STATUS).flush(invalid.body, invalid.init);
    await test.stable();

    expect(text(test.root(), '#note-error')).toBe('não pode ter caracteres de controle');
    expect(note(test).value).toBe('Texto com controle.');
    expect(document.activeElement).toBe(note(test));
  });

  it('scn_rf07_20_networkAndServerErrorsKeepWhatWasTyped', async () => {
    const test = await openDetail();
    await choose(test, 'UNDER_REVIEW');
    await typeNote(test, 'Vistoria agendada.');
    await submit(test);

    test.http.expectOne(STATUS).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    await test.stable();
    expect(text(test.root(), 'form [role=alert]')).toBe(NETWORK_MESSAGE);
    expect(note(test).value).toBe('Vistoria agendada.');
    expect(radio(test, 'UNDER_REVIEW').checked).toBe(true);
    expect(submitButton(test).disabled).toBe(false);

    await submit(test);
    test.http
      .expectOne(STATUS)
      .flush({ status: 500, code: 'INTERNAL_ERROR', message: 'x', requestId: 'req-7' }, { status: 500, statusText: 'Server Error' });
    await test.stable();
    expect(text(test.root(), 'form [role=alert]')).toContain(SERVER_MESSAGE);
    expect(text(test.root(), 'form [role=alert]')).toContain('Código para suporte: req-7');
    expect(note(test).value).toBe('Vistoria agendada.');
  });

  it('scn_rnf12_2_formIsAccessible', async () => {
    const test = await openDetail();
    await submit(test);

    expect(test.root().querySelector('form fieldset legend')).not.toBeNull();
    expect(text(test.root(), 'label[for=note]')).toBe('Observação para o cidadão');
    expect(note(test).getAttribute('aria-describedby')).toBe('note-warning note-count note-error');
    expect(test.root().querySelector('fieldset')?.getAttribute('aria-describedby')).toBe('status-error');
    expect(radio(test, 'UNDER_REVIEW').getAttribute('aria-invalid')).toBe('true');
  });
});
