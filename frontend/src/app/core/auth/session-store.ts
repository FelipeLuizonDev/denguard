import { Injectable } from '@angular/core';

/** Chave da sessão no `sessionStorage`. */
export const SESSION_KEY = 'denguard.session';

/** Papéis devolvidos pelo login (o servidor sempre usa o papel do banco). */
export type Role = 'CITIZEN' | 'AGENT' | 'ADMIN';

/** Sessão do painel. A senha nunca é guardada. */
export interface Session {
  token: string;
  /** Instante ISO 8601 em que o token deixa de valer. */
  expiresAt: string;
  role: Role;
  email: string;
}

const ROLES: readonly string[] = ['CITIZEN', 'AGENT', 'ADMIN'];

/**
 * Guarda a sessão no `sessionStorage`: sobrevive a recarregar a página e some ao fechar a aba (T1.14, P2).
 * Sessão vencida ou corrompida é apagada ao ler.
 */
@Injectable({ providedIn: 'root' })
export class SessionStore {
  save(session: Session): void {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
  }

  /** Sessão válida em `now` (milissegundos), ou `null`. */
  load(now: number): Session | null {
    const raw = sessionStorage.getItem(SESSION_KEY);
    if (raw === null) {
      return null;
    }
    const session = parse(raw);
    if (session === null || Date.parse(session.expiresAt) <= now) {
      this.clear();
      return null;
    }
    return session;
  }

  clear(): void {
    sessionStorage.removeItem(SESSION_KEY);
  }
}

function parse(raw: string): Session | null {
  let value: unknown;
  try {
    value = JSON.parse(raw);
  } catch {
    return null;
  }
  if (typeof value !== 'object' || value === null) {
    return null;
  }
  const candidate = value as Record<string, unknown>;
  const { token, expiresAt, role, email } = candidate;
  if (
    typeof token !== 'string' ||
    typeof expiresAt !== 'string' ||
    Number.isNaN(Date.parse(expiresAt)) ||
    typeof role !== 'string' ||
    !ROLES.includes(role) ||
    typeof email !== 'string'
  ) {
    return null;
  }
  return { token, expiresAt, role: role as Role, email };
}
