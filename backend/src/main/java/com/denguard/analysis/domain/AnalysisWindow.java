package com.denguard.analysis.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * Janela da análise: {@code days} dias terminando em {@code end} (instante do pedido). A janela anterior, para
 * comparação, tem o mesmo tamanho e termina em {@code start}. Intervalos fechados no início e abertos no fim.
 */
public record AnalysisWindow(int days, Instant start, Instant end) {

    /** Tamanhos aceitos (P3 da T1.10). */
    public static final Set<Integer> ALLOWED_DAYS = Set.of(7, 14, 30);

    /** Tamanho usado quando o pedido não informa. */
    public static final int DEFAULT_DAYS = 30;

    public AnalysisWindow {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!isAllowed(days) || !start.equals(end.minus(Duration.ofDays(days)))) {
            throw new IllegalArgumentException("janela inválida");
        }
    }

    public static boolean isAllowed(int days) {
        return ALLOWED_DAYS.contains(days);
    }

    /**
     * @throws IllegalArgumentException se {@code days} não for 7, 14 ou 30
     */
    public static AnalysisWindow endingAt(Instant end, int days) {
        if (!isAllowed(days)) {
            throw new IllegalArgumentException("janela deve ter 7, 14 ou 30 dias");
        }
        return new AnalysisWindow(days, end.minus(Duration.ofDays(days)), end);
    }

    /** Início da janela anterior. */
    public Instant previousStart() {
        return start.minus(Duration.ofDays(days));
    }

    public boolean containsCurrent(Instant instant) {
        return !instant.isBefore(start) && instant.isBefore(end);
    }

    public boolean containsPrevious(Instant instant) {
        return !instant.isBefore(previousStart()) && instant.isBefore(start);
    }
}
