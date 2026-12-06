import { Component, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AnalysisApi } from '../../core/analysis/analysis-api';
import { ANALYSIS_DISCLAIMER, ANALYSIS_STATUS_LABELS, FAILURE_LABELS } from '../../core/analysis/analysis-labels';
import { Analysis } from '../../core/analysis/analysis-models';
import { TRACK_OPTIONS, TrackEvent, trackAnalysis } from '../../core/analysis/track-analysis';
import { ApiProblem } from '../../core/api/api-error';
import { AnalysisResultView } from './analysis-result-view';

const NOT_FOUND_MESSAGE = 'Análise não encontrada.';

/** Motivo de o acompanhamento ter parado antes do estado final. */
type StopReason = 'timeout' | 'failures';

/**
 * Acompanhamento e resultado de um job de análise (RF09). Consulta o job a cada intervalo, um pedido por vez,
 * até o estado final; para ao sair da tela, depois de 10 minutos ou de 3 falhas seguidas.
 */
@Component({
  selector: 'app-analysis-page',
  imports: [RouterLink, AnalysisResultView],
  templateUrl: './analysis-page.html',
  styleUrl: './analysis-page.css',
})
export class AnalysisPage implements OnInit {
  private readonly api = inject(AnalysisApi);
  private readonly options = inject(TRACK_OPTIONS);
  private readonly route = inject(ActivatedRoute);
  private readonly title = inject(Title);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly disclaimer = ANALYSIS_DISCLAIMER;
  protected readonly failureLabels = FAILURE_LABELS;

  protected readonly analysis = signal<Analysis | null>(null);
  protected readonly notFound = signal(false);
  protected readonly problem = signal<ApiProblem | null>(null);
  protected readonly stopped = signal<StopReason | null>(null);
  /** A API devolveu um job igual que já estava em andamento (regra 5). */
  protected readonly reused = signal(inject(Router).currentNavigation()?.extras.state?.['reused'] === true);

  protected readonly heading = computed(() => {
    const current = this.analysis();
    if (current) {
      return `Análise de ${current.region.name}`;
    }
    return this.notFound() ? NOT_FOUND_MESSAGE : 'Análise de região';
  });

  /** Texto da região viva; só muda (e só é anunciado) quando o estado ou a tentativa mudam. */
  protected readonly progress = computed(() => {
    const current = this.analysis();
    if (!current) {
      return '';
    }
    if (current.status === 'RUNNING' && current.attempts > 0) {
      return `${ANALYSIS_STATUS_LABELS.RUNNING}, tentativa ${current.attempts}.`;
    }
    return `${ANALYSIS_STATUS_LABELS[current.status]}.`;
  });

  private id = '';
  private tracking: Subscription | undefined;

  constructor() {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>('h1')?.focus());
    this.destroyRef.onDestroy(() => this.tracking?.unsubscribe());
  }

  ngOnInit(): void {
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      this.id = params.get('id') ?? '';
      this.analysis.set(null);
      this.notFound.set(false);
      this.start();
    });
  }

  /** Volta a acompanhar depois de parar por tempo ou por falhas. */
  protected restart(): void {
    this.start();
  }

  private start(): void {
    this.tracking?.unsubscribe();
    this.stopped.set(null);
    this.problem.set(null);
    this.tracking = trackAnalysis(() => this.api.get(this.id), this.options).subscribe((event) => this.handle(event));
  }

  private handle(event: TrackEvent): void {
    switch (event.type) {
      case 'update':
        this.show(event.analysis);
        break;
      case 'error':
        this.problem.set(event.problem);
        break;
      case 'fatal':
        if (event.problem.code === 'ANALYSIS_NOT_FOUND' || event.problem.code === 'MALFORMED_REQUEST') {
          this.analysis.set(null);
          this.notFound.set(true);
          this.title.setTitle('Análise não encontrada | Denguard');
        } else {
          this.problem.set(event.problem);
        }
        break;
      case 'stopped':
        this.stopped.set(event.reason);
        break;
    }
  }

  private show(analysis: Analysis): void {
    const hadResult = this.analysis()?.result != null;
    this.analysis.set(analysis);
    this.problem.set(null);
    this.title.setTitle(`Análise de ${analysis.region.name} | Denguard`);
    if (analysis.status === 'COMPLETED' && analysis.result && !hadResult) {
      afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>('.level')?.focus(), { injector: this.injector });
    }
  }
}
