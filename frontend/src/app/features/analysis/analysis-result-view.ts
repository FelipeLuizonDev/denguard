import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LEVEL_LABELS, formatIndicatorValue, indicatorLabel } from '../../core/analysis/analysis-labels';
import { Analysis, AnalysisResult } from '../../core/analysis/analysis-models';
import { formatDateTime } from '../../shared/date-time';

/**
 * Resultado concluído (regra 7 da T1.16): nível em texto, justificativa, evidências, limitações, recomendações,
 * procedência e indicadores do snapshot. Tudo como texto, sem `innerHTML`, e sem porcentagem de confiança.
 */
@Component({
  selector: 'app-analysis-result-view',
  imports: [RouterLink],
  templateUrl: './analysis-result-view.html',
  styleUrl: './analysis-result-view.css',
})
export class AnalysisResultView {
  readonly analysis = input.required<Analysis>();
  readonly result = input.required<AnalysisResult>();

  protected readonly levelLabels = LEVEL_LABELS;
  protected readonly indicatorLabel = indicatorLabel;
  protected readonly formatValue = formatIndicatorValue;
  protected readonly formatDateTime = formatDateTime;

  protected readonly window = computed(() => {
    const { windowDays, windowStart, windowEnd } = this.analysis();
    return `Últimos ${windowDays} dias: ${formatDateTime(windowStart)} a ${formatDateTime(windowEnd)}`;
  });
}
