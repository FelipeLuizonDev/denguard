import { ReportStatus } from '../reports/report-status';

/** Limites retangulares de uma região (`RegionBoundsResponse`). */
export interface RegionBounds {
  latMin: number;
  latMax: number;
  lonMin: number;
  lonMax: number;
}

/** Região atendida (`GET /api/public/regions`). */
export interface Region {
  id: string;
  name: string;
  bounds: RegionBounds;
}

/** Ponto do mapa público (`PublicMapPointResponse`, T1.09): coordenadas com 3 casas, sem dado pessoal. */
export interface MapPoint {
  publicId: string;
  region: { id: string; name: string };
  latitude: number;
  longitude: number;
  status: ReportStatus;
}
