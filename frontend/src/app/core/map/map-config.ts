import { InjectionToken } from '@angular/core';
import { environment } from '../../../environments/environment';

/** Servidor das imagens de fundo do mapa (ADR 0009). Nunca recebe token nem dado do usuário. */
export interface MapConfig {
  tileUrl: string;
  attribution: string;
}

export const MAP_CONFIG = new InjectionToken<MapConfig>('MAP_CONFIG', {
  providedIn: 'root',
  factory: () => ({ tileUrl: environment.mapTileUrl, attribution: environment.mapAttribution }),
});
