import { ReportStatus } from './report-status';

/** Região da denúncia, atribuída pelo servidor. */
export interface RegionSummary {
  id: string;
  name: string;
}

/** Denúncia vista pelo agente (`AgentReportResponse`, T1.08), com a `version` para o PATCH. */
export interface AgentReport {
  id: string;
  status: ReportStatus;
  region: RegionSummary;
  description: string;
  latitude: number;
  longitude: number;
  photoUrl: string;
  createdAt: string;
  updatedAt: string;
  version: number;
}

/** Página da API (`PageResponse`, T1.07). */
export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

/** Item do histórico visto pelo agente (`AgentStatusHistoryResponse`). O painel não mostra `responsibleId` (P4). */
export interface StatusHistoryEntry {
  previousStatus: ReportStatus;
  newStatus: ReportStatus;
  note: string;
  createdAt: string;
  responsibleId?: string;
}

/** Corpo de `PATCH /api/reports/{id}/status` (`ChangeStatusRequest`). */
export interface ChangeStatusRequest {
  status: ReportStatus;
  note: string;
  version: number;
}
