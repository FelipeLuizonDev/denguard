import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { API_BASE_URL } from '../api/api-config';
import { AuthService } from './auth.service';

/**
 * Envia o token só para a API do Denguard, nunca para outro host nem no próprio login. Um 401 numa requisição
 * autenticada encerra a sessão e leva ao login, guardando a rota atual (o logout trata o próprio 401).
 */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const apiBaseUrl = inject(API_BASE_URL);
  const auth = inject(AuthService);
  const router = inject(Router);
  const token = auth.session()?.token;
  const toApi = request.url.startsWith(`${apiBaseUrl}/`);
  const isLogin = request.url === `${apiBaseUrl}/api/auth/login`;
  const isLogout = request.url === `${apiBaseUrl}/api/auth/logout`;
  if (!token || !toApi || isLogin) {
    return next(request);
  }
  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && !isLogout && auth.session()) {
        auth.expire(router.url);
      }
      return throwError(() => error);
    }),
  );
};
