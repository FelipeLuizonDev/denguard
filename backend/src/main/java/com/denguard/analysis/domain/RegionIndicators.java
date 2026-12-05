package com.denguard.analysis.domain;

import com.denguard.report.domain.ReportStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Indicadores agregados de uma região numa janela (T1.10, regra 4). Só denúncias criadas antes do fim da janela
 * contam, para o snapshot não depender de quando o worker pegou o job; idades são medidas no fim da janela.
 */
public record RegionIndicators(List<Indicator> indicators) {

    public RegionIndicators {
        indicators = List.copyOf(indicators);
    }

    /**
     * @param facts denúncias da região (qualquer data); as criadas a partir do fim da janela são ignoradas
     */
    public static RegionIndicators compute(AnalysisWindow window, Collection<ReportFact> facts) {
        Map<ReportStatus, Long> current = new EnumMap<>(ReportStatus.class);
        for (ReportStatus status : ReportStatus.values()) {
            current.put(status, 0L);
        }
        long previous = 0;
        long open = 0;
        Instant oldestOpen = null;
        for (ReportFact fact : facts) {
            if (!fact.createdAt().isBefore(window.end())) {
                continue;
            }
            if (window.containsCurrent(fact.createdAt())) {
                current.merge(fact.status(), 1L, Long::sum);
            } else if (window.containsPrevious(fact.createdAt())) {
                previous++;
            }
            if (!fact.status().isFinal()) {
                open++;
                if (oldestOpen == null || fact.createdAt().isBefore(oldestOpen)) {
                    oldestOpen = fact.createdAt();
                }
            }
        }
        long total = current.values().stream().mapToLong(Long::longValue).sum();
        long pending = current.get(ReportStatus.REGISTERED) + current.get(ReportStatus.UNDER_REVIEW)
                + current.get(ReportStatus.IN_PROGRESS);
        long finalized = current.get(ReportStatus.RESOLVED) + current.get(ReportStatus.DISMISSED);

        List<Indicator> list = new ArrayList<>();
        list.add(count("current.total", total));
        list.add(count("current.registered", current.get(ReportStatus.REGISTERED)));
        list.add(count("current.underReview", current.get(ReportStatus.UNDER_REVIEW)));
        list.add(count("current.inProgress", current.get(ReportStatus.IN_PROGRESS)));
        list.add(count("current.resolved", current.get(ReportStatus.RESOLVED)));
        list.add(count("current.dismissed", current.get(ReportStatus.DISMISSED)));
        list.add(count("previous.total", previous));
        list.add(count("change.absolute", total - previous));
        if (previous > 0) {
            list.add(ratio("change.percent", (total - previous) * 100, previous, 1));
        }
        if (total > 0) {
            list.add(ratio("current.pendingShare", pending, total, 2));
        }
        if (finalized > 0) {
            list.add(ratio("current.dismissedShare", current.get(ReportStatus.DISMISSED), finalized, 2));
        }
        list.add(count("open.now", open));
        if (oldestOpen != null) {
            list.add(count("open.oldestDays", Duration.between(oldestOpen, window.end()).toDays()));
        }
        return new RegionIndicators(list);
    }

    /** Indicadores por {@code id}, na ordem do snapshot. */
    public Map<String, BigDecimal> asMap() {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        indicators.forEach(indicator -> map.put(indicator.id(), indicator.value()));
        return Collections.unmodifiableMap(map);
    }

    private static Indicator count(String id, long value) {
        return new Indicator(id, BigDecimal.valueOf(value));
    }

    private static Indicator ratio(String id, long numerator, long denominator, int scale) {
        return new Indicator(id, BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), scale, RoundingMode.HALF_UP));
    }
}
