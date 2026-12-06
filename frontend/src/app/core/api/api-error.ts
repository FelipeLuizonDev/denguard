import { HttpErrorResponse } from '@angular/common/http';

/** Mensagem quando a API não responde (sem rede, servidor fora do ar, CORS). */
export const NETWORK_MESSAGE = 'Não foi possível falar com o servidor. Verifique a conexão e tente de novo.';

/** Mensagem para falhas do servidor (5xx) ou respostas fora do formato padrão. */
export const SERVER_MESSAGE = 'Algo deu errado do nosso lado. Tente de novo em instantes.';

/** Erro da API já interpretado para a tela. */
export interface ApiProblem {
  /** `api`: erro padrão 4xx; `server`: 5xx ou falha desconhecida; `network`: sem resposta. */
  kind: 'api' | 'server' | 'network';
  status: number;
  code?: string;
  message: string;
  /** Mensagens por campo, como em `VALIDATION_FAILED`. */
  fields: Record<string, string>;
  /** Código de correlação para suporte. */
  requestId?: string;
}

interface StandardErrorBody {
  code: string;
  message: string;
  fields?: Record<string, string>;
  requestId?: string;
}

/**
 * Converte uma falha HTTP no {@link ApiProblem}. Lê o corpo padrão `{status, code, message, fields, requestId}`
 * quando existir; nos 5xx mostra uma mensagem genérica, mantendo o `requestId` para suporte.
 */
export function readApiError(error: unknown): ApiProblem {
  if (!(error instanceof HttpErrorResponse)) {
    return { kind: 'server', status: 0, message: SERVER_MESSAGE, fields: {} };
  }
  if (error.status === 0) {
    return { kind: 'network', status: 0, message: NETWORK_MESSAGE, fields: {} };
  }
  const body = isStandardBody(error.error) ? error.error : null;
  const requestId = body?.requestId ?? error.headers?.get('X-Request-Id') ?? undefined;
  if (error.status >= 500) {
    return { kind: 'server', status: error.status, code: body?.code, message: SERVER_MESSAGE, fields: {}, requestId };
  }
  return {
    kind: 'api',
    status: error.status,
    code: body?.code,
    message: body?.message ?? SERVER_MESSAGE,
    fields: body?.fields ?? {},
    requestId,
  };
}

function isStandardBody(value: unknown): value is StandardErrorBody {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  const fields = candidate['fields'];
  return (
    typeof candidate['code'] === 'string' &&
    typeof candidate['message'] === 'string' &&
    (fields === undefined || (typeof fields === 'object' && fields !== null))
  );
}
