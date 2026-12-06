/**
 * Configuração de produção. O endereço público da API é definido na publicação (T1.21); não é segredo,
 * mas precisa estar em CORS_ORIGINS do backend.
 */
export const environment = {
  apiBaseUrl: 'https://api.denguard.example',
  /** Servidor de mapas do protótipo (ADR 0009); trocar por provedor com contrato antes de uso real. */
  mapTileUrl: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
  mapAttribution: '© OpenStreetMap contributors',
};
