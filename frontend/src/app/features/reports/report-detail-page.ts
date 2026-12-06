import { Component, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ApiProblem, readApiError } from '../../core/api/api-error';
import { readQueueQuery, toQueryParams } from '../../core/reports/queue-query';
import { ReportApi } from '../../core/reports/report-api';
import { NOT_FOUND_MESSAGE } from '../../core/reports/report-messages';
import { AgentReport, StatusHistoryEntry } from '../../core/reports/report-models';
import { STATUS_LABELS } from '../../core/reports/report-status';
import { formatDateTime } from '../../shared/date-time';
import { ReportPhoto } from './report-photo';
import { StatusChangeForm } from './status-change-form';
import { StatusHistoryList } from './status-history-list';

/**
 * Detalhe da denúncia para o agente (RF07, RF15): dados, foto, mudança de status e histórico. Falhas da foto
 * ou do histórico não derrubam o resto da tela.
 */
@Component({
  selector: 'app-report-detail-page',
  imports: [RouterLink, ReportPhoto, StatusChangeForm, StatusHistoryList],
  templateUrl: './report-detail-page.html',
  styleUrl: './report-detail-page.css',
})
export class ReportDetailPage implements OnInit {
  private readonly api = inject(ReportApi);
  private readonly route = inject(ActivatedRoute);
  private readonly title = inject(Title);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly labels = STATUS_LABELS;
  protected readonly formatDateTime = formatDateTime;
  protected readonly notFoundMessage = NOT_FOUND_MESSAGE;

  protected readonly report = signal<AgentReport | null>(null);
  protected readonly notFound = signal(false);
  protected readonly problem = signal<ApiProblem | null>(null);
  protected readonly history = signal<StatusHistoryEntry[] | null>(null);
  protected readonly historyError = signal<string | null>(null);
  protected readonly confirmation = signal<string | null>(null);
  protected readonly backParams = signal(toQueryParams({ status: null, page: 0 }));

  private id = '';
  private reportRequest: Subscription | undefined;
  private historyRequest: Subscription | undefined;

  ngOnInit(): void {
    this.route.queryParamMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => this.backParams.set(toQueryParams(readQueueQuery(params).query)));
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      this.id = params.get('id') ?? '';
      this.report.set(null);
      this.history.set(null);
      this.notFound.set(false);
      this.confirmation.set(null);
      this.loadReport(true);
      this.loadHistory();
    });
    this.destroyRef.onDestroy(() => {
      this.reportRequest?.unsubscribe();
      this.historyRequest?.unsubscribe();
    });
  }

  /** Mudança aceita: mostra o status novo, recarrega o histórico e confirma em `role="status"`. */
  protected onChanged(updated: AgentReport): void {
    this.report.set(updated);
    this.loadHistory();
    this.confirmation.set(`Status alterado para ${STATUS_LABELS[updated.status]}.`);
    this.focusAfterRender('.confirmation');
  }

  /** A denúncia mudou no servidor: recarrega detalhe e histórico, mantendo a tela. */
  protected onStale(): void {
    this.confirmation.set(null);
    this.loadReport(false);
    this.loadHistory();
  }

  private loadReport(focusTitle: boolean): void {
    this.reportRequest?.unsubscribe();
    this.problem.set(null);
    this.reportRequest = this.api.get(this.id).subscribe({
      next: (report) => {
        this.report.set(report);
        this.title.setTitle(`Denúncia de ${formatDateTime(report.createdAt)} | Denguard`);
        if (focusTitle) {
          this.focusAfterRender('h1');
        }
      },
      error: (error: unknown) => {
        const problem = readApiError(error);
        if (problem.code === 'REPORT_NOT_FOUND' || problem.code === 'MALFORMED_REQUEST') {
          this.report.set(null);
          this.notFound.set(true);
          this.title.setTitle('Denúncia não encontrada | Denguard');
          return;
        }
        this.problem.set(problem);
      },
    });
  }

  private loadHistory(): void {
    this.historyRequest?.unsubscribe();
    this.historyError.set(null);
    this.historyRequest = this.api.history(this.id).subscribe({
      next: (entries) => this.history.set(entries),
      error: (error: unknown) => this.historyError.set(readApiError(error).message),
    });
  }

  private focusAfterRender(selector: string): void {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus(), {
      injector: this.injector,
    });
  }
}
