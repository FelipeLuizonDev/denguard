/** Configuração de desenvolvimento: a API roda em localhost:8080 (origem já liberada no CORS do backend). */
export const environment = {
  apiBaseUrl: 'http://localhost:8080',
  /** Servidor de mapas do protótipo (ADR 0009); trocar por provedor com contrato antes de uso real. */
  mapTileUrl: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
  mapAttribution: '© OpenStreetMap contributors',
};
