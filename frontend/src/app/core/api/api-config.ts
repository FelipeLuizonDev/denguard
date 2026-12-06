import { InjectionToken } from '@angular/core';
import { environment } from '../../../environments/environment';

/** Endereço base da API do Denguard, sem barra no final. Os testes trocam o valor. */
export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => environment.apiBaseUrl.replace(/\/+$/, ''),
});
