import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EMPTY, catchError, switchMap, tap } from 'rxjs';
import { ApiProblem, readApiError } from '../../core/api/api-error';
import { QueueQuery, readQueueQuery, toQueryParams } from '../../core/reports/queue-query';
import { ReportApi } from '../../core/reports/report-api';
import { AgentReport, PageResponse } from '../../core/reports/report-models';
import { REPORT_STATUSES, STATUS_LABELS, isReportStatus } from '../../core/reports/report-status';
import { excerpt } from '../../core/reports/status-note';
import { formatDateTime } from '../../shared/date-time';

/**
 * Fila de atendimento do agente (RF07): denúncias das mais antigas para as mais novas, com filtro por um status
 * e paginação. Filtro e página ficam na URL, para o voltar do navegador e o recarregar manterem o estado.
 */
@Component({
  selector: 'app-report-list-page',
  imports: [RouterLink],
  templateUrl: './report-list-page.html',
  styleUrl: './report-list-page.css',
})
export class ReportListPage implements OnInit {
  private readonly api = inject(ReportApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly statuses = REPORT_STATUSES;
  protected readonly labels = STATUS_LABELS;
  protected readonly excerpt = excerpt;
  protected readonly formatDateTime = formatDateTime;

  protected readonly query = signal<QueueQuery>({ status: null, page: 0 });
  protected readonly result = signal<PageResponse<AgentReport> | null>(null);
  protected readonly loading = signal(false);
  protected readonly problem = signal<ApiProblem | null>(null);

  ngOnInit(): void {
    this.route.queryParamMap
      .pipe(
        switchMap((params) => {
          const { query, valid } = readQueueQuery(params);
          if (!valid) {
            this.go(query, true);
            return EMPTY;
          }
          this.query.set(query);
          this.loading.set(true);
          this.problem.set(null);
          return this.api.queue(query).pipe(
            tap((result) => this.show(query, result)),
            catchError((error: unknown) => {
              this.loading.set(false);
              this.result.set(null);
              this.problem.set(readApiError(error));
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe();
  }

  /** Texto da região viva: carregando ou quantas denúncias há. */
  protected liveMessage(): string {
    if (this.loading()) {
      return 'Carregando denúncias…';
    }
    const result = this.result();
    if (!result) {
      return '';
    }
    return result.totalItems === 1 ? '1 denúncia encontrada.' : `${result.totalItems} denúncias encontradas.`;
  }

  /** Parâmetros que o detalhe recebe para o "Voltar para a fila". */
  protected backParams(): ReturnType<typeof toQueryParams> {
    return toQueryParams(this.query());
  }

  protected filter(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.go({ status: isReportStatus(value) ? value : null, page: 0 });
  }

  protected previous(): void {
    this.go({ ...this.query(), page: Math.max(this.query().page - 1, 0) });
  }

  protected next(): void {
    this.go({ ...this.query(), page: this.query().page + 1 });
  }

  private show(query: QueueQuery, result: PageResponse<AgentReport>): void {
    const lastPage = Math.max(result.totalPages - 1, 0);
    if (query.page > lastPage) {
      this.go({ ...query, page: lastPage }, true);
      return;
    }
    this.result.set(result);
    this.loading.set(false);
  }

  private go(query: QueueQuery, replaceUrl = false): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toQueryParams(query), replaceUrl });
  }
}
