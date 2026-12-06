import { ReportStatus, STATUS_LABELS } from '../reports/report-status';
import { MapPoint, Region } from './map-models';

/** Status que o mapa público mostra (T1.09): só denúncias não finalizadas. */
export type OpenStatus = Extract<ReportStatus, 'REGISTERED' | 'UNDER_REVIEW' | 'IN_PROGRESS'>;

export const MAP_STATUSES: readonly OpenStatus[] = ['REGISTERED', 'UNDER_REVIEW', 'IN_PROGRESS'];

/** Cores dos pontos; a legenda sempre traz o rótulo junto (RNF12). */
const COLORS: Readonly<Record<OpenStatus, string>> = {
  REGISTERED: '#b36b00',
  UNDER_REVIEW: '#1a5fb4',
  IN_PROGRESS: '#6b3fa0',
};

export interface PointStyle {
  color: string;
  label: string;
}

/** Linha da tabela alternativa ao mapa. */
export interface RegionCount {
  region: Region;
  total: number;
  counts: Record<OpenStatus, number>;
}

/** Cantos sudoeste e nordeste do retângulo da região, no formato `[lat, lon]` do Leaflet. */
export function regionCorners(region: Region): [[number, number], [number, number]] {
  const { latMin, latMax, lonMin, lonMax } = region.bounds;
  return [
    [latMin, lonMin],
    [latMax, lonMax],
  ];
}

/** Cor e rótulo do ponto pelo status. */
export function pointStyle(status: OpenStatus): PointStyle {
  return { color: COLORS[status], label: STATUS_LABELS[status] };
}

export function isOpenStatus(status: ReportStatus): status is OpenStatus {
  return (MAP_STATUSES as readonly ReportStatus[]).includes(status);
}

/** Contagem de pontos por região e status, na ordem das regiões; regiões sem pontos aparecem com zero. */
export function countByRegion(regions: readonly Region[], points: readonly MapPoint[]): RegionCount[] {
  const rows = new Map<string, RegionCount>(
    regions.map((region) => [region.id, { region, total: 0, counts: { REGISTERED: 0, UNDER_REVIEW: 0, IN_PROGRESS: 0 } }]),
  );
  for (const point of points) {
    const row = rows.get(point.region.id);
    if (row && isOpenStatus(point.status)) {
      row.counts[point.status]++;
      row.total++;
    }
  }
  return [...rows.values()];
}
