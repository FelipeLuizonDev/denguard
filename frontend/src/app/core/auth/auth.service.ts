import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, map, of } from 'rxjs';
import { API_BASE_URL } from '../api/api-config';
import { LOGOUT_MESSAGE, SESSION_ENDED_MESSAGE, SESSION_EXPIRED_MESSAGE } from './auth-messages';
import { safeReturnUrl } from './return-url';
import { Role, Session, SessionStore } from './session-store';

/** Resposta de `POST /api/auth/login`. */
interface LoginResponse {
  token: string;
  type: 'Bearer';
  expiresAt: string;
  role: Role;
}

/** Resultado do login: só o agente entra no painel (T1.14, P4). */
export type LoginOutcome = 'AGENT' | 'NOT_AGENT';

/**
 * Sessão do agente no painel: login, logout e fim da sessão por expiração ou por 401 da API.
 * O servidor continua sendo a barreira real; aqui só se decide o que mostrar.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly store = inject(SessionStore);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  private readonly current = signal<Session | null>(null);
  private expiryTimer: ReturnType<typeof setTimeout> | undefined;
  private notice: string | null = null;

  /** Sessão vigente, ou `null`. */
  readonly session = this.current.asReadonly();

  /** Há sessão de agente. */
  readonly isAgent = computed(() => this.current()?.role === 'AGENT');

  constructor() {
    const stored = this.store.load(Date.now());
    if (stored) {
      this.start(stored);
    }
  }

  /**
   * Entra na API. Agente: guarda a sessão. Cidadão ou administrador: descarta o token sem chamar o logout,
   * que encerraria também as sessões dele no celular (ADR 0004). Falhas chegam como `HttpErrorResponse`.
   */
  login(email: string, password: string): Observable<LoginOutcome> {
    return this.http.post<LoginResponse>(`${this.apiBaseUrl}/api/auth/login`, { email, password }).pipe(
      map((response) => {
        if (response.role !== 'AGENT') {
          return 'NOT_AGENT';
        }
        const session: Session = { token: response.token, expiresAt: response.expiresAt, role: response.role, email };
        this.store.save(session);
        this.start(session);
        return 'AGENT';
      }),
    );
  }

  /** Sai na API e encerra a sessão local mesmo se a chamada falhar. */
  logout(): Observable<void> {
    return this.http.post(`${this.apiBaseUrl}/api/auth/logout`, null).pipe(
      catchError(() => of(null)),
      map(() => this.end(LOGOUT_MESSAGE)),
    );
  }

  /** Encerra a sessão porque a API respondeu 401; guarda a rota para voltar depois do login. */
  expire(returnUrl?: string): void {
    this.end(SESSION_ENDED_MESSAGE, returnUrl);
  }

  /** Descarta a sessão local sem navegar (quem chama decide o destino), deixando uma mensagem para o login. */
  discard(notice: string): void {
    clearTimeout(this.expiryTimer);
    this.expiryTimer = undefined;
    this.store.clear();
    this.current.set(null);
    this.notice = notice;
  }

  /** Mensagem pendente para a tela de login; lida uma única vez. */
  takeNotice(): string | null {
    const notice = this.notice;
    this.notice = null;
    return notice;
  }

  private start(session: Session): void {
    this.current.set(session);
    clearTimeout(this.expiryTimer);
    const remaining = Date.parse(session.expiresAt) - Date.now();
    this.expiryTimer = setTimeout(() => this.end(SESSION_EXPIRED_MESSAGE), Math.max(remaining, 0));
  }

  private end(notice: string, returnUrl?: string): void {
    this.discard(notice);
    const queryParams = returnUrl ? { returnUrl: safeReturnUrl(returnUrl) } : {};
    void this.router.navigate(['/login'], { queryParams });
  }
}
