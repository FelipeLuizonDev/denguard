import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { NETWORK_MESSAGE, SERVER_MESSAGE, readApiError } from './api-error';

const body = (status: number, code: string, message: string, fields: Record<string, string> = {}) => ({
  status,
  code,
  message,
  fields,
  requestId: 'req-1',
});

describe('readApiError', () => {
  it('scn_rf02_11_keepsApiMessageAndFields', () => {
    const problem = readApiError(
      new HttpErrorResponse({
        status: 400,
        error: body(400, 'VALIDATION_FAILED', 'Há campos inválidos.', { email: 'formato inválido' }),
      }),
    );

    expect(problem).toEqual({
      kind: 'api',
      status: 400,
      code: 'VALIDATION_FAILED',
      message: 'Há campos inválidos.',
      fields: { email: 'formato inválido' },
      requestId: 'req-1',
    });
  });

  it('scn_rf02_19_networkFailureHasFriendlyMessage', () => {
    const problem = readApiError(new HttpErrorResponse({ status: 0, error: new ProgressEvent('error') }));

    expect(problem.kind).toBe('network');
    expect(problem.message).toBe(NETWORK_MESSAGE);
    expect(problem.fields).toEqual({});
  });

  it('scn_rf02_19_serverErrorShowsGenericMessageAndRequestId', () => {
    const problem = readApiError(
      new HttpErrorResponse({ status: 500, error: body(500, 'INTERNAL_ERROR', 'Erro interno.') }),
    );

    expect(problem.kind).toBe('server');
    expect(problem.message).toBe(SERVER_MESSAGE);
    expect(problem.requestId).toBe('req-1');
  });

  it('scn_rf02_19_serverErrorWithoutBodyUsesTheRequestIdHeader', () => {
    const problem = readApiError(
      new HttpErrorResponse({
        status: 502,
        headers: new HttpHeaders({ 'X-Request-Id': 'req-2' }),
        error: 'Bad Gateway',
      }),
    );

    expect(problem.kind).toBe('server');
    expect(problem.code).toBeUndefined();
    expect(problem.requestId).toBe('req-2');
  });

  it('scn_rf02_19_clientErrorWithoutStandardBodyFallsBackToServerMessage', () => {
    const problem = readApiError(new HttpErrorResponse({ status: 404, error: 'texto qualquer' }));

    expect(problem.kind).toBe('api');
    expect(problem.message).toBe(SERVER_MESSAGE);
    expect(problem.fields).toEqual({});
  });

  it('scn_rf02_19_unknownErrorIsTreatedAsServerError', () => {
    expect(readApiError(new Error('boom')).message).toBe(SERVER_MESSAGE);
  });
});
