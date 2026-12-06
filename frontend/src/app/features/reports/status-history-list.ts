import { Component, input } from '@angular/core';
import { StatusHistoryEntry } from '../../core/reports/report-models';
import { STATUS_LABELS } from '../../core/reports/report-status';
import { formatDateTime } from '../../shared/date-time';

/** Histórico de status em ordem cronológica (RF15). O responsável não aparece nesta fase (P4). */
@Component({
  selector: 'app-status-history-list',
  template: `
    @if (error(); as message) {
      <p class="history-error">{{ message }}</p>
    } @else if (entries(); as list) {
      @if (list.length === 0) {
        <p class="history-empty">Nenhuma mudança de status ainda.</p>
      } @else {
        <ol class="history">
          @for (entry of list; track $index) {
            <li>
              <time [attr.datetime]="entry.createdAt">{{ formatDateTime(entry.createdAt) }}</time>
              <p class="transition">{{ labels[entry.previousStatus] }} → {{ labels[entry.newStatus] }}</p>
              <p class="note">{{ entry.note }}</p>
            </li>
          }
        </ol>
      }
    } @else {
      <p class="history-loading">Carregando histórico…</p>
    }
  `,
  styles: `
    .history {
      margin: 0;
      padding-left: var(--space-5);
    }

    li {
      padding: var(--space-2) 0;
      border-bottom: 1px solid var(--color-border);
    }

    time {
      color: var(--color-muted);
      font-size: 0.875rem;
    }

    p {
      margin: 0;
    }

    .transition {
      font-weight: 600;
    }

    .note {
      white-space: pre-line;
      overflow-wrap: anywhere;
    }

    .history-error,
    .history-empty,
    .history-loading {
      color: var(--color-muted);
    }
  `,
})
export class StatusHistoryList {
  readonly entries = input<StatusHistoryEntry[] | null>(null);
  readonly error = input<string | null>(null);

  protected readonly labels = STATUS_LABELS;
  protected readonly formatDateTime = formatDateTime;
}
