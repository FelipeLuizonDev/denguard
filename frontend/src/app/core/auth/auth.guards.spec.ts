import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { NOT_AGENT_MESSAGE } from './auth-messages';
import { authGuard, guestGuard, roleGuard } from './auth.guards';
import { AuthService } from './auth.service';
import { SESSION_KEY } from './session-store';

function setup(role: string | null) {
  sessionStorage.clear();
  if (role) {
    sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({ token: 't', expiresAt: '2999-01-01T00:00:00Z', role, email: 'a@b.c' }),
    );
  }
  TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
  return { router: TestBed.inject(Router), auth: TestBed.inject(AuthService) };
}

const state = (url: string) => ({ url }) as RouterStateSnapshot;
const route = {} as ActivatedRouteSnapshot;
const run = (guard: typeof authGuard, url = '/panel') =>
  TestBed.runInInjectionContext(() => guard(route, state(url)));

describe('guards', () => {
  it('scn_rf02_18_withoutSessionGoesToLoginWithReturnUrl', () => {
    const { router } = setup(null);

    const result = run(authGuard) as UrlTree;

    expect(router.serializeUrl(result)).toBe('/login?returnUrl=%2Fpanel');
  });

  it('scn_rf02_18_agentPassesBothGuards', () => {
    setup('AGENT');

    expect(run(authGuard)).toBe(true);
    expect(run(roleGuard('AGENT'))).toBe(true);
  });

  it('scn_rf02_18_otherRoleIsSentToLoginWithMessage', () => {
    const { router, auth } = setup('CITIZEN');

    const result = run(roleGuard('AGENT')) as UrlTree;

    expect(router.serializeUrl(result)).toBe('/login');
    expect(auth.session()).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
    expect(auth.takeNotice()).toBe(NOT_AGENT_MESSAGE);
  });

  it('scn_rf02_18_agentOnLoginGoesToPanel', () => {
    const { router } = setup('AGENT');

    const result = run(guestGuard, '/login') as UrlTree;

    expect(router.serializeUrl(result)).toBe('/panel');
  });

  it('scn_rf02_18_visitorStaysOnLogin', () => {
    setup(null);

    expect(run(guestGuard, '/login')).toBe(true);
  });
});
