import { ParamMap } from '@angular/router';
import { ReportStatus, isReportStatus } from './report-status';

/** Filtro e página da fila, guardados na URL. `status` nulo significa "Todos". */
export interface QueueQuery {
  status: ReportStatus | null;
  page: number;
}

/** Leitura da URL: `valid` é falso quando algum valor foi trocado pelo padrão. */
export interface QueueQueryRead {
  query: QueueQuery;
  valid: boolean;
}

const PAGE_PATTERN = /^\d+$/;

/** Lê `status` e `page` da URL; valores desconhecidos voltam ao padrão ("Todos", página 0). */
export function readQueueQuery(params: ParamMap): QueueQueryRead {
  let valid = true;
  const rawStatus = params.get('status');
  let status: ReportStatus | null = null;
  if (rawStatus !== null) {
    if (isReportStatus(rawStatus)) {
      status = rawStatus;
    } else {
      valid = false;
    }
  }
  const rawPage = params.get('page');
  let page = 0;
  if (rawPage !== null) {
    if (PAGE_PATTERN.test(rawPage) && Number.isSafeInteger(Number(rawPage))) {
      page = Number(rawPage);
    } else {
      valid = false;
    }
  }
  return { query: { status, page }, valid };
}

/** Parâmetros de URL da fila; os valores padrão viram `null` para sumir da URL. */
export function toQueryParams(query: QueueQuery): { status: ReportStatus | null; page: number | null } {
  return { status: query.status, page: query.page > 0 ? query.page : null };
}
