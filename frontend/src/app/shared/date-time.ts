import { formatDate } from '@angular/common';

/**
 * Data e hora no formato brasileiro (`dd/MM/yyyy HH:mm`), no fuso do navegador. O padrão é só numérico, então o
 * locale `en-US` (o único carregado) dá o mesmo resultado que o `pt-BR`.
 */
export function formatDateTime(iso: string): string {
  return formatDate(iso, 'dd/MM/yyyy HH:mm', 'en-US');
}
