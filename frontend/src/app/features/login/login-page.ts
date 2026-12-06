import { Component, DestroyRef, ElementRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { readApiError } from '../../core/api/api-error';
import { NOT_AGENT_MESSAGE } from '../../core/auth/auth-messages';
import { AuthService } from '../../core/auth/auth.service';
import { safeReturnUrl } from '../../core/auth/return-url';

type Field = 'email' | 'password';

const REQUIRED: Record<Field, string> = { email: 'Informe o e-mail.', password: 'Informe a senha.' };
const INVALID_EMAIL = 'Informe um e-mail válido, como nome@exemplo.com.';

/**
 * Tela de login do painel (RF02). Valida no cliente antes de enviar, mostra os erros junto aos campos e as
 * mensagens gerais numa região de alerta (RNF12). Só o agente segue para o painel.
 */
@Component({
  selector: 'app-login-page',
  imports: [ReactiveFormsModule],
  templateUrl: './login-page.html',
  styleUrl: './login-page.css',
})
export class LoginPage implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });

  protected readonly pending = signal(false);
  protected readonly submitted = signal(false);
  protected readonly alert = signal<string | null>(null);
  protected readonly requestId = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  private readonly serverErrors = signal<Partial<Record<Field, string>>>({});

  ngOnInit(): void {
    this.notice.set(this.auth.takeNotice());
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      if (Object.keys(this.serverErrors()).length > 0) {
        this.serverErrors.set({});
      }
    });
  }

  /** Mensagem de erro do campo, ou `null`. O erro do servidor tem prioridade. */
  protected fieldError(field: Field): string | null {
    const server = this.serverErrors()[field];
    if (server) {
      return server;
    }
    const control = this.form.controls[field];
    if (control.valid || !(control.touched || control.dirty || this.submitted())) {
      return null;
    }
    return control.hasError('required') ? REQUIRED[field] : INVALID_EMAIL;
  }

  submit(): void {
    if (this.pending()) {
      return;
    }
    this.submitted.set(true);
    this.alert.set(null);
    this.requestId.set(null);
    this.notice.set(null);
    this.serverErrors.set({});
    if (this.form.invalid) {
      this.focusFirstInvalid();
      return;
    }
    const { email, password } = this.form.getRawValue();
    this.pending.set(true);
    this.auth
      .login(email.trim(), password)
      .pipe(finalize(() => this.pending.set(false)))
      .subscribe({
        next: (outcome) => {
          if (outcome === 'AGENT') {
            void this.router.navigateByUrl(safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl')));
            return;
          }
          this.clearPassword();
          this.alert.set(NOT_AGENT_MESSAGE);
        },
        error: (error: unknown) => this.showProblem(error),
      });
  }

  private showProblem(error: unknown): void {
    const problem = readApiError(error);
    if (problem.code === 'INVALID_CREDENTIALS') {
      this.clearPassword();
    }
    const fields: Partial<Record<Field, string>> = {};
    for (const field of ['email', 'password'] as const) {
      if (problem.fields[field]) {
        fields[field] = problem.fields[field];
      }
    }
    this.serverErrors.set(fields);
    this.alert.set(problem.message);
    this.requestId.set(problem.kind === 'server' ? (problem.requestId ?? null) : null);
    if (Object.keys(fields).length > 0) {
      this.focusFirstInvalid();
    }
  }

  private clearPassword(): void {
    this.form.controls.password.reset('', { emitEvent: false });
  }

  private focusFirstInvalid(): void {
    const field = (['email', 'password'] as const).find((name) => this.fieldError(name) !== null);
    if (field) {
      this.host.nativeElement.querySelector<HTMLInputElement>(`#${field}`)?.focus();
    }
  }
}
