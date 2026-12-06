import { Component, DestroyRef, ElementRef, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { ApiProblem, readApiError } from '../../core/api/api-error';
import { ReportApi } from '../../core/reports/report-api';
import {
  CLOSED_MESSAGE,
  DISMISS_CONFIRMATION,
  NOTE_REQUIRED,
  NOTE_TOO_LONG,
  NOTE_WARNING,
  STATUS_REQUIRED,
  VERSION_CONFLICT_MESSAGE,
} from '../../core/reports/report-messages';
import { AgentReport } from '../../core/reports/report-models';
import { ReportStatus, STATUS_LABELS, allowedTransitions } from '../../core/reports/report-status';
import { NOTE_MAX_LENGTH, codePointLength, noteProblem } from '../../core/reports/status-note';

type Field = 'status' | 'note';

/** A partir de quantos caracteres o contador é anunciado a leitores de tela. */
const ANNOUNCE_FROM = 450;

function noteValidator(control: AbstractControl<string>): ValidationErrors | null {
  const problem = noteProblem(control.value ?? '');
  return problem ? { [problem]: true } : null;
}

/**
 * Formulário de mudança de status (RF07). Só oferece as transições do ADR 0003, exige a observação, envia a
 * `version` lida e trata os conflitos: em 409 avisa o detalhe para recarregar, mantendo a observação digitada.
 */
@Component({
  selector: 'app-status-change-form',
  imports: [ReactiveFormsModule],
  templateUrl: './status-change-form.html',
  styleUrl: './status-change-form.css',
})
export class StatusChangeForm implements OnInit {
  private readonly api = inject(ReportApi);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly destroyRef = inject(DestroyRef);

  readonly report = input.required<AgentReport>();
  /** Mudança aceita pela API, com o status e a `version` novos. */
  readonly changed = output<AgentReport>();
  /** A denúncia mudou no servidor (409): o detalhe precisa recarregar. */
  readonly stale = output<void>();

  protected readonly form = new FormGroup({
    status: new FormControl<ReportStatus | null>(null, { validators: [Validators.required] }),
    note: new FormControl('', { nonNullable: true, validators: [noteValidator] }),
  });

  protected readonly labels = STATUS_LABELS;
  protected readonly warning = NOTE_WARNING;
  protected readonly closedMessage = CLOSED_MESSAGE;
  protected readonly maxLength = NOTE_MAX_LENGTH;
  protected readonly options = computed(() => allowedTransitions(this.report().status));

  protected readonly pending = signal(false);
  protected readonly submitted = signal(false);
  protected readonly problem = signal<ApiProblem | null>(null);
  protected readonly alertMessage = signal<string | null>(null);
  protected readonly noteLength = signal(0);
  private readonly serverErrors = signal<Partial<Record<Field, string>>>({});

  ngOnInit(): void {
    this.form.controls.note.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((value) => {
      this.noteLength.set(codePointLength(value));
      this.clearServerError('note');
    });
    this.form.controls.status.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.clearServerError('status'));
  }

  /** Texto anunciado só perto do limite, para não falar a cada tecla. */
  protected liveCount(): string {
    return this.noteLength() > ANNOUNCE_FROM ? `${this.noteLength()} de ${NOTE_MAX_LENGTH}` : '';
  }

  /** Mensagem de erro do campo, ou `null`. O erro do servidor tem prioridade. */
  protected fieldError(field: Field): string | null {
    const server = this.serverErrors()[field];
    if (server) {
      return server;
    }
    const control = this.form.controls[field];
    if (!this.submitted() || control.valid) {
      return null;
    }
    if (field === 'status') {
      return STATUS_REQUIRED;
    }
    return control.hasError('tooLong') ? NOTE_TOO_LONG : NOTE_REQUIRED;
  }

  protected noteDescribedBy(): string {
    return this.fieldError('note') ? 'note-warning note-count note-error' : 'note-warning note-count';
  }

  submit(): void {
    if (this.pending()) {
      return;
    }
    this.submitted.set(true);
    this.problem.set(null);
    this.alertMessage.set(null);
    this.serverErrors.set({});
    if (this.form.invalid) {
      this.focusFirstInvalid();
      return;
    }
    const status = this.form.controls.status.value as ReportStatus;
    if (status === 'DISMISSED' && !window.confirm(DISMISS_CONFIRMATION)) {
      return;
    }
    const report = this.report();
    this.pending.set(true);
    this.api
      .changeStatus(report.id, { status, note: this.form.controls.note.value.trim(), version: report.version })
      .pipe(finalize(() => this.pending.set(false)))
      .subscribe({
        next: (updated) => {
          this.form.reset({ status: null, note: '' });
          this.submitted.set(false);
          this.changed.emit(updated);
        },
        error: (error: unknown) => this.showProblem(error),
      });
  }

  private showProblem(error: unknown): void {
    const problem = readApiError(error);
    if (problem.code === 'VERSION_CONFLICT' || problem.code === 'INVALID_STATUS_TRANSITION') {
      this.alertMessage.set(problem.code === 'VERSION_CONFLICT' ? VERSION_CONFLICT_MESSAGE : problem.message);
      this.form.controls.status.reset(null);
      this.submitted.set(false);
      this.stale.emit();
      return;
    }
    const fields: Partial<Record<Field, string>> = {};
    for (const field of ['status', 'note'] as const) {
      if (problem.fields[field]) {
        fields[field] = problem.fields[field];
      }
    }
    this.serverErrors.set(fields);
    this.problem.set(problem);
    this.alertMessage.set(problem.message);
    if (Object.keys(fields).length > 0) {
      this.focusFirstInvalid();
    }
  }

  private clearServerError(field: Field): void {
    if (this.serverErrors()[field]) {
      this.serverErrors.update((errors) => ({ ...errors, [field]: undefined }));
    }
  }

  private focusFirstInvalid(): void {
    if (this.fieldError('status')) {
      this.host.nativeElement.querySelector<HTMLInputElement>('input[type=radio]')?.focus();
      return;
    }
    if (this.fieldError('note')) {
      this.host.nativeElement.querySelector<HTMLTextAreaElement>('#note')?.focus();
    }
  }
}
