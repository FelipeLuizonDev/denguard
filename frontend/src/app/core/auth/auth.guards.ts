import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { NOT_AGENT_MESSAGE } from './auth-messages';
import { AuthService } from './auth.service';
import { DEFAULT_AFTER_LOGIN } from './return-url';
import { Role } from './session-store';

/** Exige sessão; sem ela, vai ao login guardando a rota pedida. */
export const authGuard: CanActivateFn = (_route, state) => {
  if (inject(AuthService).session()) {
    return true;
  }
  return inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
};

/**
 * Exige um dos papéis. Com outro papel, descarta a sessão local (sem logout na API, que encerraria as sessões
 * do usuário em outros aparelhos) e volta ao login com a mensagem de acesso só para agentes.
 */
export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const role = auth.session()?.role;
    if (role && roles.includes(role)) {
      return true;
    }
    auth.discard(NOT_AGENT_MESSAGE);
    return inject(Router).createUrlTree(['/login']);
  };
}

/** Tela de login: um agente que já entrou vai direto para o painel. */
export const guestGuard: CanActivateFn = () => {
  if (inject(AuthService).isAgent()) {
    return inject(Router).createUrlTree([DEFAULT_AFTER_LOGIN]);
  }
  return true;
};
