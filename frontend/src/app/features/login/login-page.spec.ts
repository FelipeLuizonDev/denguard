import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { API_BASE_URL } from '../../core/api/api-config';
import { NETWORK_MESSAGE, SERVER_MESSAGE } from '../../core/api/api-error';
import { LOGOUT_MESSAGE, NOT_AGENT_MESSAGE } from '../../core/auth/auth-messages';
import { authInterceptor } from '../../core/auth/auth.interceptor';
import { AuthService } from '../../core/auth/auth.service';
import { LoginPage } from './login-page';

const API = 'http://api.test';
const LOGIN = `${API}/api/auth/login`;

interface Page {
  fixture: ComponentFixture<LoginPage>;
  http: HttpTestingController;
  router: Router;
  el: HTMLElement;
}

async function render(returnUrl: string | null = null, notice: string | null = null): Promise<Page> {
  sessionStorage.clear();
  TestBed.configureTestingModule({
    imports: [LoginPage],
    providers: [
      provideRouter([]),
      provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: API },
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(returnUrl ? { returnUrl } : {}) } } },
    ],
  });
  if (notice) {
    TestBed.inject(AuthService).discard(notice);
  }
  const router = TestBed.inject(Router);
  vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
  const fixture = TestBed.createComponent(LoginPage);
  document.body.appendChild(fixture.nativeElement);
  await fixture.whenStable();
  return { fixture, http: TestBed.inject(HttpTestingController), router, el: fixture.nativeElement as HTMLElement };
}

function input(el: HTMLElement, id: string): HTMLInputElement {
  return el.querySelector(`#${id}`) as HTMLInputElement;
}

async function type(page: Page, id: string, value: string): Promise<void> {
  const field = input(page.el, id);
  field.value = value;
  field.dispatchEvent(new Event('input'));
  await page.fixture.whenStable();
}

async function submit(page: Page): Promise<void> {
  (page.el.querySelector('button[type=submit]') as HTMLButtonElement).click();
  await page.fixture.whenStable();
}

async function fillAndSubmit(page: Page, email = 'agente@example.com', password = 'senha-forte-123'): Promise<void> {
  await type(page, 'email', email);
  await type(page, 'password', password);
  await submit(page);
}

const text = (el: HTMLElement, selector: string) => el.querySelector(selector)?.textContent?.trim() ?? '';

describe('LoginPage', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf02_9_agentLoginGoesToTheReturnUrl', async () => {
    const page = await render('/panel/reports');

    await fillAndSubmit(page, ' agente@example.com ');
    const request = page.http.expectOne(LOGIN);
    expect(request.request.body).toEqual({ email: 'agente@example.com', password: 'senha-forte-123' });
    request.flush({ token: 't', type: 'Bearer', expiresAt: '2999-01-01T00:00:00Z', role: 'AGENT' });
    await page.fixture.whenStable();

    expect(page.router.navigateByUrl).toHaveBeenCalledWith('/panel/reports');
  });

  it('scn_rf02_9_externalReturnUrlFallsBackToThePanel', async () => {
    const page = await render('//evil.example');

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush({ token: 't', type: 'Bearer', expiresAt: '2999-01-01T00:00:00Z', role: 'AGENT' });
    await page.fixture.whenStable();

    expect(page.router.navigateByUrl).toHaveBeenCalledWith('/panel');
  });

  it('scn_rf02_9_pendingRequestDisablesTheButtonAndBlocksDoubleSubmit', async () => {
    const page = await render();

    await fillAndSubmit(page);
    const button = page.el.querySelector('button[type=submit]') as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    expect(button.textContent?.trim()).toBe('Entrando…');
    page.fixture.componentInstance.submit();

    page.http.expectOne(LOGIN).flush({ token: 't', type: 'Bearer', expiresAt: '2999-01-01T00:00:00Z', role: 'AGENT' });
    await page.fixture.whenStable();
    expect(button.disabled).toBe(false);
  });

  it('scn_rf02_10_invalidFormSendsNoRequest', async () => {
    const page = await render();

    await submit(page);

    expect(text(page.el, '#email-error')).toBe('Informe o e-mail.');
    expect(text(page.el, '#password-error')).toBe('Informe a senha.');
    page.http.expectNone(LOGIN);

    await type(page, 'email', 'sem-arroba');
    expect(text(page.el, '#email-error')).toBe('Informe um e-mail válido, como nome@exemplo.com.');
    await submit(page);
    page.http.expectNone(LOGIN);
  });

  it('scn_rf02_11_invalidCredentialsShowApiMessageAndClearPassword', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush(
      { status: 401, code: 'INVALID_CREDENTIALS', message: 'E-mail ou senha inválidos.', fields: {}, requestId: 'r' },
      { status: 401, statusText: 'Unauthorized' },
    );
    await page.fixture.whenStable();

    expect(text(page.el, '[role=alert]')).toContain('E-mail ou senha inválidos.');
    expect(input(page.el, 'password').value).toBe('');
    expect(input(page.el, 'email').value).toBe('agente@example.com');
    expect(page.router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('scn_rf02_11_validationFieldsAppearNextToTheFields', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush(
      { status: 400, code: 'VALIDATION_FAILED', message: 'Há campos inválidos.', fields: { email: 'deve ser um e-mail válido' } },
      { status: 400, statusText: 'Bad Request' },
    );
    await page.fixture.whenStable();

    expect(text(page.el, '#email-error')).toBe('deve ser um e-mail válido');
    expect(input(page.el, 'email').getAttribute('aria-invalid')).toBe('true');

    await type(page, 'email', 'outro@example.com');
    expect(page.el.querySelector('#email-error')).toBeNull();
  });

  it('scn_rf02_12_tooManyAttemptsShowsApiMessageAndReenablesTheButton', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush(
      { status: 429, code: 'TOO_MANY_ATTEMPTS', message: 'Muitas tentativas de entrar. Tente novamente mais tarde.', fields: {} },
      { status: 429, statusText: 'Too Many Requests' },
    );
    await page.fixture.whenStable();

    expect(text(page.el, '[role=alert]')).toContain('Muitas tentativas de entrar.');
    expect((page.el.querySelector('button[type=submit]') as HTMLButtonElement).disabled).toBe(false);
  });

  it('scn_rf02_13_citizenSeesTheAppMessage', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush({ token: 't', type: 'Bearer', expiresAt: '2999-01-01T00:00:00Z', role: 'CITIZEN' });
    await page.fixture.whenStable();

    expect(text(page.el, '[role=alert]')).toContain(NOT_AGENT_MESSAGE);
    expect(page.router.navigateByUrl).not.toHaveBeenCalled();
    expect(input(page.el, 'password').value).toBe('');
  });

  it('scn_rf02_19_networkFailureShowsFriendlyMessage', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).error(new ProgressEvent('error'));
    await page.fixture.whenStable();

    expect(text(page.el, '[role=alert]')).toContain(NETWORK_MESSAGE);
  });

  it('scn_rf02_19_serverErrorShowsTheRequestId', async () => {
    const page = await render();

    await fillAndSubmit(page);
    page.http.expectOne(LOGIN).flush(
      { status: 500, code: 'INTERNAL_ERROR', message: 'Erro interno.', fields: {}, requestId: 'req-9' },
      { status: 500, statusText: 'Server Error' },
    );
    await page.fixture.whenStable();

    expect(text(page.el, '[role=alert]')).toContain(SERVER_MESSAGE);
    expect(text(page.el, '[role=alert]')).toContain('Código para suporte: req-9');
  });

  it('scn_rf02_17_noticeFromTheSessionIsShownOnce', async () => {
    const page = await render(null, LOGOUT_MESSAGE);

    expect(text(page.el, '[role=status]')).toBe(LOGOUT_MESSAGE);
    expect(TestBed.inject(AuthService).takeNotice()).toBeNull();
  });

  it('scn_rnf12_1_formIsAccessible', async () => {
    const page = await render();

    for (const id of ['email', 'password']) {
      expect(page.el.querySelector(`label[for=${id}]`)?.textContent?.trim()).toBeTruthy();
      expect(input(page.el, id).getAttribute('aria-invalid')).toBeNull();
    }
    expect(page.el.querySelector('[role=alert]')).not.toBeNull();

    await type(page, 'email', 'agente@example.com');
    await submit(page);

    const password = input(page.el, 'password');
    expect(password.getAttribute('aria-invalid')).toBe('true');
    expect(password.getAttribute('aria-describedby')).toBe('password-error');
    expect(document.activeElement).toBe(password);
    expect(input(page.el, 'email').getAttribute('aria-invalid')).toBeNull();
  });
});
