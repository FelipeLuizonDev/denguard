import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { API_BASE_URL } from '../api/api-config';
import { AuthService } from './auth.service';

/** Envia o token só para a API do Denguard, nunca para outro host nem no próprio login. */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const apiBaseUrl = inject(API_BASE_URL);
  const token = inject(AuthService).session()?.token;
  const toApi = request.url.startsWith(`${apiBaseUrl}/`);
  const isLogin = request.url === `${apiBaseUrl}/api/auth/login`;
  if (!token || !toApi || isLogin) {
    return next(request);
  }
  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};
