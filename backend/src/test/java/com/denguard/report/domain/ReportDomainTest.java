package com.denguard.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.denguard.region.domain.GeoPoint;
import com.denguard.region.domain.Region;
import com.denguard.user.domain.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Regras puras da denúncia, sem Spring: descrição, status inicial e criação (T1.06); visibilidade (T1.07);
 * mudança de status (T1.08).
 */
class ReportDomainTest {

    private static final Instant NOW = Instant.parse("2026-12-05T13:00:00Z");
    private static final Region REGION = new Region(UUID.randomUUID(), "Centro", -1, 1, -1, 1);

    @Test
    void scn_rf03_6_descriptionRequiredAndSizeCountedInCodePoints() {
        assertThat(ReportDescription.violation(null)).contains("validation.required");
        assertThat(ReportDescription.violation("   \n\t ")).contains("validation.required");
        assertThat(ReportDescription.violation("123456789")).contains("validation.description.size");
        assertThat(ReportDescription.violation("  123456789  ")).contains("validation.description.size");
        assertThat(ReportDescription.violation("1234567890")).isEmpty();
        assertThat(ReportDescription.violation("a".repeat(1000))).isEmpty();
        assertThat(ReportDescription.violation("a".repeat(1001))).contains("validation.description.size");

        // Acentos e emoji contam como 1 caractere, como no VARCHAR do PostgreSQL.
        assertThat(ReportDescription.violation("ã".repeat(10))).isEmpty();
        String mosquito = "🦟";
        assertThat(mosquito.length()).isEqualTo(2);
        assertThat(ReportDescription.violation(mosquito.repeat(10))).isEmpty();
        assertThat(ReportDescription.violation(mosquito.repeat(1000))).isEmpty();
        assertThat(ReportDescription.violation(mosquito.repeat(1001))).contains("validation.description.size");
    }

    @Test
    void scn_rf03_6_controlCharactersRejectedExceptLineBreaksAndTabs() {
        assertThat(ReportDescription.violation("Pneus\ncom\r\nágua\tparada")).isEmpty();
        assertThat(ReportDescription.violation("Pneus com\u0007 água parada"))
                .contains("validation.description.invalidCharacters");
        assertThat(ReportDescription.violation("Pneus com\u0000 água parada"))
                .contains("validation.description.invalidCharacters");
        assertThat(ReportDescription.violation("Pneus com\u001B água parada"))
                .contains("validation.description.invalidCharacters");
    }

    @Test
    void scn_rf03_6_descriptionIsStrippedBeforeStoring() {
        assertThat(ReportDescription.normalize("  Pneus com água parada \n")).isEqualTo("Pneus com água parada");
    }

    @Test
    void scn_rf03_1_newReportStartsRegisteredWithoutHistory() {
        UUID id = UUID.randomUUID();
        UUID publicId = UUID.randomUUID();
        UUID author = UUID.randomUUID();

        Report report = Report.register(id, publicId, author, REGION, "  Pneus com água parada no quintal  ",
                new GeoPoint(-0.5, 0.25), "123e4567-e89b-12d3-a456-426614174000.jpg", NOW);

        assertThat(report.getId()).isEqualTo(id);
        assertThat(report.getPublicId()).isEqualTo(publicId);
        assertThat(report.getAuthorId()).isEqualTo(author);
        assertThat(report.getRegion()).isEqualTo(REGION);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.REGISTERED);
        assertThat(report.getDescription()).isEqualTo("Pneus com água parada no quintal");
        assertThat(report.getLatitude()).isEqualTo(-0.5);
        assertThat(report.getLongitude()).isEqualTo(0.25);
        assertThat(report.getPhotoKey()).isEqualTo("123e4567-e89b-12d3-a456-426614174000.jpg");
        assertThat(report.getCreatedAt()).isEqualTo(NOW);
        assertThat(report.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void scn_rf03_1_reportRequiresDistinctIdsAndValidDescription() {
        UUID same = UUID.randomUUID();
        GeoPoint point = new GeoPoint(0, 0);

        assertThatThrownBy(() -> Report.register(same, same, UUID.randomUUID(), REGION,
                "Pneus com água parada", point, "k.jpg", NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Report.register(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), REGION,
                "curta", point, "k.jpg", NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reportStatusesFollowAdr0003() {
        assertThat(ReportStatus.values()).extracting(Enum::name)
                .containsExactly("REGISTERED", "UNDER_REVIEW", "IN_PROGRESS", "RESOLVED", "DISMISSED");
    }

    @Test
    void reportToStringHidesDescriptionAndCoordinates() {
        Report report = Report.register(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), REGION,
                "Endereço da casa do vizinho", new GeoPoint(-0.123456, 0.654321), "k.jpg", NOW);

        assertThat(report.toString()).contains("REGISTERED")
                .doesNotContain("vizinho").doesNotContain("0.123456").doesNotContain("0.654321");
    }

    @Test
    void scn_rnf04_18_onlyAuthorAndAgentsCanSeeReport() {
        UUID author = UUID.randomUUID();
        Report report = Report.register(UUID.randomUUID(), UUID.randomUUID(), author, REGION,
                "Pneus com água parada", new GeoPoint(0, 0), "k.jpg", NOW);

        assertThat(report.isVisibleTo(author, Role.CITIZEN)).isTrue();
        assertThat(report.isVisibleTo(UUID.randomUUID(), Role.AGENT)).isTrue();
        assertThat(report.isVisibleTo(UUID.randomUUID(), Role.CITIZEN)).isFalse();
        assertThat(report.isVisibleTo(UUID.randomUUID(), Role.ADMIN)).isFalse();
        // Sem hierarquia de papéis (T1.03): nem o próprio ID com papel de administrador dá acesso.
        assertThat(report.isVisibleTo(author, Role.ADMIN)).isFalse();
        assertThat(report.isVisibleTo(null, null)).isFalse();
    }

    @Test
    void scn_rf07_1_changeStatusUpdatesReportAndReturnsHistory() {
        Report report = newReport();
        UUID agent = UUID.randomUUID();
        Instant later = NOW.plusSeconds(3600);

        StatusHistory history = report.changeStatus(ReportStatus.UNDER_REVIEW, "  Vistoria agendada  ", agent, later);

        assertThat(report.getStatus()).isEqualTo(ReportStatus.UNDER_REVIEW);
        assertThat(report.getUpdatedAt()).isEqualTo(later);
        assertThat(report.getCreatedAt()).isEqualTo(NOW);
        assertThat(history.getId()).isNotNull();
        assertThat(history.getReportId()).isEqualTo(report.getId());
        assertThat(history.getPreviousStatus()).isEqualTo(ReportStatus.REGISTERED);
        assertThat(history.getNewStatus()).isEqualTo(ReportStatus.UNDER_REVIEW);
        assertThat(history.getResponsibleId()).isEqualTo(agent);
        assertThat(history.getNote()).isEqualTo("Vistoria agendada");
        assertThat(history.getCreatedAt()).isEqualTo(later);
        assertThat(history.toString()).doesNotContain("Vistoria");
    }

    @Test
    void scn_rf07_3_invalidTransitionLeavesReportUnchanged() {
        Report report = newReport();

        InvalidStatusTransitionException e = catchThrowableOfType(InvalidStatusTransitionException.class,
                () -> report.changeStatus(ReportStatus.RESOLVED, "Resolvido", UUID.randomUUID(), NOW.plusSeconds(1)));

        assertThat(e.from()).isEqualTo(ReportStatus.REGISTERED);
        assertThat(e.to()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.REGISTERED);
        assertThat(report.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void scn_rf07_4_changeStatusRequiresValidNoteAndResponsible() {
        Report report = newReport();

        assertThatThrownBy(() -> report.changeStatus(ReportStatus.UNDER_REVIEW, "  ", UUID.randomUUID(), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> report.changeStatus(ReportStatus.UNDER_REVIEW, "ok", null, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.REGISTERED);
    }

    private static Report newReport() {
        return Report.register(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), REGION,
                "Pneus com água parada", new GeoPoint(0, 0), "k.jpg", NOW);
    }
}
