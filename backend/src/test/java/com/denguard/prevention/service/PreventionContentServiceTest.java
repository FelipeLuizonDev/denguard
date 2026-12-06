package com.denguard.prevention.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.denguard.prevention.domain.PreventionArticle;
import com.denguard.prevention.domain.PreventionCategory;
import com.denguard.prevention.domain.PreventionContent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import tools.jackson.databind.json.JsonMapper;

/**
 * Carga do pacote de conteúdo na subida: o pacote real é válido e um pacote ausente ou inválido impede a
 * aplicação de iniciar (T1.13).
 */
class PreventionContentServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final Clock TODAY = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZONE);

    @Test
    void scn_rf12_4_realPackageLoadsWithFiveArticlesInOrder() {
        PreventionContent content = service("2026-12-v1").content();

        assertThat(content.contentVersion()).isEqualTo("2026-12-v1");
        assertThat(content.articles()).extracting(PreventionArticle::slug).containsExactly(
                "what-is-dengue", "eliminate-breeding-sites", "personal-protection", "warning-signs",
                "how-to-report");
        assertThat(content.articles()).extracting(PreventionArticle::category).containsExactly(
                PreventionCategory.HEALTH, PreventionCategory.HEALTH, PreventionCategory.HEALTH,
                PreventionCategory.HEALTH, PreventionCategory.PLATFORM);
    }

    @Test
    void scn_rf12_6_missingPackageFailsFast() {
        assertThatThrownBy(() -> service("1999-01-v9"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1999-01-v9");
    }

    @Test
    void scn_rf12_6_invalidPackageFailsFastListingEveryProblem() {
        assertThatThrownBy(() -> service("test-invalid"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-invalid")
                .hasMessageContaining("insecure-source.sources[0].url:")
                .hasMessageContaining("insecure-source.reviewedAt:");
    }

    @Test
    void scn_rf12_6_malformedJsonFailsFast() {
        assertThatThrownBy(() -> service("test-malformed"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-malformed");
    }

    @Test
    void scn_rf12_6_unknownFieldFailsFast() {
        assertThatThrownBy(() -> service("test-unknown-field"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-unknown-field");
    }

    private static PreventionContentService service(String version) {
        return new PreventionContentService(version, new DefaultResourceLoader(), JsonMapper.builder().build(),
                TODAY);
    }
}
