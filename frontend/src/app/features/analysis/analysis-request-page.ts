import { Component, ElementRef, Injector, OnInit, afterNextRender, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AnalysisApi } from '../../core/analysis/analysis-api';
import { WINDOW_OPTIONS } from '../../core/analysis/analysis-labels';
import { WindowDays } from '../../core/analysis/analysis-models';
import { ApiProblem, readApiError } from '../../core/api/api-error';
import { Region } from '../../core/map/map-models';
import { PublicMapApi } from '../../core/map/public-map-api';

type Field = 'regionId' | 'windowDays';

const DEFAULT_WINDOW: WindowDays = 30;
const REGION_REQUIRED = 'Escolha a região.';

/**
 * Um job com `requestedAt` anterior ao clique por mais que esta folga é o igual já em andamento que a API
 * devolveu (regra 5 da T1.16); a folga cobre diferença de relógio entre navegador e servidor.
 */
const REUSE_TOLERANCE_MS = 2_000;

function readWindow(value: string | null): WindowDays {
  const days = Number(value);
  return (WINDOW_OPTIONS as readonly number[]).includes(days) ? (days as WindowDays) : DEFAULT_WINDOW;
}

/** Pedido de análise de região (RF09): região, janela e envio; a resposta 202 abre o acompanhamento. */
@Component({
  selector: 'app-analysis-request-page',
  imports: [ReactiveFormsModule],
  templateUrl: './analysis-request-page.html',
  styleUrl: './analysis-request-page.css',
})
export class AnalysisRequestPage implements OnInit {
  private readonly analyses = inject(AnalysisApi);
  private readonly publicMap = inject(PublicMapApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  protected readonly windows = WINDOW_OPTIONS;
  protected readonly form = new FormGroup({
    regionId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    windowDays: new FormControl<WindowDays>(DEFAULT_WINDOW, { nonNullable: true }),
  });

  protected readonly regions = signal<Region[] | null>(null);
  protected readonly loadProblem = signal<ApiProblem | null>(null);
  protected readonly problem = signal<ApiProblem | null>(null);
  protected readonly pending = signal(false);
  protected readonly submitted = signal(false);
  private readonly serverErrors = signal<Partial<Record<Field, string>>>({});

  constructor() {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>('h1')?.focus());
    this.form.controls.regionId.valueChanges.subscribe(() => this.clearServerError('regionId'));
    this.form.controls.windowDays.valueChanges.subscribe(() => this.clearServerError('windowDays'));
  }

  ngOnInit(): void {
    const params = this.route.snapshot.queryParamMap;
    this.publicMap.regions().subscribe({
      next: (regions) => {
        const regionId = params.get('regionId') ?? '';
        this.form.setValue({
          regionId: regions.some((region) => region.id === regionId) ? regionId : '',
          windowDays: readWindow(params.get('windowDays')),
        });
        this.regions.set(regions);
      },
      error: (error: unknown) => this.loadProblem.set(readApiError(error)),
    });
  }

  /** Mensagem de erro do campo, ou `null`. O erro do servidor tem prioridade. */
  protected fieldError(field: Field): string | null {
    const server = this.serverErrors()[field];
    if (server) {
      return server;
    }
    return field === 'regionId' && this.submitted() && this.form.controls.regionId.invalid ? REGION_REQUIRED : null;
  }

  protected submit(): void {
    if (this.pending()) {
      return;
    }
    this.submitted.set(true);
    this.problem.set(null);
    this.serverErrors.set({});
    if (this.form.invalid) {
      this.focusFirstInvalid();
      return;
    }
    const { regionId, windowDays } = this.form.getRawValue();
    const clickedAt = Date.now();
    this.pending.set(true);
    this.analyses
      .request(regionId, windowDays)
      .pipe(finalize(() => this.pending.set(false)))
      .subscribe({
        next: (job) => {
          const reused = Date.parse(job.requestedAt) < clickedAt - REUSE_TOLERANCE_MS;
          void this.router.navigate(['/panel/analyses', job.id], { replaceUrl: true, state: { reused } });
        },
        error: (error: unknown) => this.showProblem(readApiError(error)),
      });
  }

  private showProblem(problem: ApiProblem): void {
    const fields: Partial<Record<Field, string>> = {};
    for (const field of ['regionId', 'windowDays'] as const) {
      if (problem.fields[field]) {
        fields[field] = problem.fields[field];
      }
    }
    this.serverErrors.set(fields);
    this.problem.set(problem);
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
    const selector = this.fieldError('regionId') ? '#region' : this.fieldError('windowDays') ? 'input[name=windowDays]:checked' : null;
    if (selector) {
      afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus(), { injector: this.injector });
    }
  }
}
