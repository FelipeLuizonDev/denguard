package com.denguard.prevention.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * Regras do pacote de conteúdo de prevenção, conferidas sem Spring (T1.13, SCN-RF12-5).
 */
class PreventionContentValidatorTest {

    private static final String VERSION = "2026-12-v1";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
    private static final PreventionSource MINISTRY = new PreventionSource("Dengue", "Ministério da Saúde",
            "https://www.gov.br/saude/pt-br/assuntos/saude-de-a-a-z/d/dengue", "2026-12-05");

    @Test
    void scn_rf12_5_validContentHasNoProblems() {
        assertThat(validate(content(health("what-is-dengue"), platform("how-to-report")))).isEmpty();
    }

    @Test
    void scn_rf12_5_officialDomainsAndSubdomainsAreAccepted() {
        List<PreventionSource> sources = List.of(
                source("https://www.paho.org/pt/topicos/dengue"),
                source("https://www.who.int/news-room/fact-sheets/detail/dengue-and-severe-dengue"),
                source("https://gov.br/saude"));
        for (PreventionSource official : sources) {
            assertThat(validate(content(health("a", article -> withSources(article, List.of(official))))))
                    .as(official.url()).isEmpty();
        }
    }

    @Test
    void scn_rf12_5_healthArticleNeedsAnOfficialHttpsSource() {
        PreventionContent content = content(
                health("no-source", article -> withSources(article, List.of())),
                health("unofficial", article -> withSources(article, List.of(source("https://exemplo.com.br/dengue")))),
                health("look-alike", article -> withSources(article, List.of(source("https://gov.br.exemplo.com/x")))),
                health("plain-http", article -> withSources(article, List.of(source("http://www.gov.br/saude")))),
                health("no-url", article -> withSources(article, List.of(
                        new PreventionSource("Equipe", "Equipe Denguard", null, "2026-12-05")))));

        assertThat(validate(content)).anySatisfy(problem -> assertThat(problem).startsWith("no-source.sources:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("unofficial.sources:")
                        .contains("fonte oficial"))
                .anySatisfy(problem -> assertThat(problem).startsWith("look-alike.sources:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("plain-http.sources[0].url:")
                        .contains("https"))
                .anySatisfy(problem -> assertThat(problem).startsWith("no-url.sources[0].url:"));
    }

    @Test
    void scn_rf12_5_platformArticleMayCiteTheTeamWithoutUrl() {
        assertThat(validate(content(platform("how-to-report")))).isEmpty();
    }

    @Test
    void scn_rf12_5_slugsMustBeValidAndUnique() {
        PreventionContent content = content(health("Bad_Slug"), health("dup"), health("dup"),
                health("a".repeat(61)), health("trailing-"));

        assertThat(validate(content))
                .anySatisfy(problem -> assertThat(problem).startsWith("Bad_Slug.slug:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("dup.slug:").contains("repetido"))
                .anySatisfy(problem -> assertThat(problem).startsWith("a".repeat(61) + ".slug:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("trailing-.slug:"));
    }

    @Test
    void scn_rf12_5_datesMustBeValidAndNotInTheFuture() {
        PreventionContent content = content(
                health("future", article -> withReviewedAt(article, "2026-12-06")),
                health("bad-date", article -> withReviewedAt(article, "05/12/2026")),
                health("future-access", article -> withSources(article, List.of(new PreventionSource("Dengue",
                        "Ministério da Saúde", MINISTRY.url(), "2027-01-01")))),
                health("today", article -> withReviewedAt(article, "2026-12-05")));

        assertThat(validate(content))
                .anySatisfy(problem -> assertThat(problem).startsWith("future.reviewedAt:").contains("futura"))
                .anySatisfy(problem -> assertThat(problem).startsWith("bad-date.reviewedAt:").contains("AAAA-MM-DD"))
                .anySatisfy(problem -> assertThat(problem).startsWith("future-access.sources[0].accessedAt:"))
                .noneSatisfy(problem -> assertThat(problem).startsWith("today."));
    }

    @Test
    void scn_rf12_5_textMustBePlainWithoutMarkup() {
        PreventionContent content = content(
                health("html-title", article -> withTitle(article, "Dengue <b>já</b>")),
                health("html-item", article -> withSections(article, List.of(
                        new PreventionSection("Onde", List.of(), List.of("Calhas > ralos"))))));

        assertThat(validate(content))
                .anySatisfy(problem -> assertThat(problem).startsWith("html-title.title:").contains("< ou >"))
                .anySatisfy(problem -> assertThat(problem).startsWith("html-item.sections[0].items[0]:"));
    }

    @Test
    void scn_rf12_5_sectionsNeedContentAndRespectLimits() {
        List<PreventionSection> seven = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            seven.add(section());
        }
        PreventionContent content = content(
                health("empty-section", article -> withSections(article, List.of(
                        new PreventionSection("Vazia", List.of(), List.of())))),
                health("no-sections", article -> withSections(article, List.of())),
                health("too-many", article -> withSections(article, seven)),
                health("long-title", article -> withTitle(article, "x".repeat(121))),
                health("long-summary", article -> withSummary(article, "x".repeat(301))),
                health("long-paragraph", article -> withSections(article, List.of(
                        new PreventionSection("Texto", List.of("x".repeat(801)), List.of())))),
                health("blank-heading", article -> withSections(article, List.of(
                        new PreventionSection(" ", List.of("Texto."), List.of())))));

        assertThat(validate(content))
                .anySatisfy(problem -> assertThat(problem).startsWith("empty-section.sections[0]:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("no-sections.sections:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("too-many.sections:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("long-title.title:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("long-summary.summary:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("long-paragraph.sections[0].paragraphs[0]:"))
                .anySatisfy(problem -> assertThat(problem).startsWith("blank-heading.sections[0].heading:"));
    }

    @Test
    void scn_rf12_5_versionMustMatchTheFileAndContentCannotBeEmpty() {
        PreventionContent other = new PreventionContent("2026-11-v9", List.of(health("a")));
        PreventionContent empty = new PreventionContent(VERSION, List.of());

        assertThat(PreventionContentValidator.validate(other, VERSION, TODAY))
                .anySatisfy(problem -> assertThat(problem).startsWith("contentVersion:").contains(VERSION));
        assertThat(PreventionContentValidator.validate(empty, VERSION, TODAY))
                .anySatisfy(problem -> assertThat(problem).startsWith("articles:"));
    }

    @Test
    void scn_rf12_5_missingFieldsAreReportedInsteadOfFailing() {
        PreventionArticle blank = new PreventionArticle(null, null, null, null, null, null, null);

        assertThat(validate(content(blank)))
                .anySatisfy(problem -> assertThat(problem).contains("slug:"))
                .anySatisfy(problem -> assertThat(problem).contains("category:"))
                .anySatisfy(problem -> assertThat(problem).contains("reviewedAt:"));
    }

    // Construtores de apoio ----------------------------------------------------------------------------------

    private static List<String> validate(PreventionContent content) {
        return PreventionContentValidator.validate(content, VERSION, TODAY);
    }

    private static PreventionContent content(PreventionArticle... articles) {
        return new PreventionContent(VERSION, List.of(articles));
    }

    private static PreventionArticle health(String slug) {
        return health(slug, UnaryOperator.identity());
    }

    private static PreventionArticle health(String slug, UnaryOperator<PreventionArticle> change) {
        return change.apply(new PreventionArticle(slug, PreventionCategory.HEALTH, "Título", "Resumo.",
                List.of(section()), List.of(MINISTRY), "2026-12-05"));
    }

    private static PreventionArticle platform(String slug) {
        return new PreventionArticle(slug, PreventionCategory.PLATFORM, "Como denunciar", "Resumo.",
                List.of(section()), List.of(new PreventionSource("Como funciona o Denguard", "Equipe Denguard",
                        null, "2026-12-05")), "2026-12-05");
    }

    private static PreventionSection section() {
        return new PreventionSection("Onde procurar", List.of("Parágrafo."), List.of("Calhas"));
    }

    private static PreventionSource source(String url) {
        return new PreventionSource("Dengue", "Órgão", url, "2026-12-05");
    }

    private static PreventionArticle withSources(PreventionArticle a, List<PreventionSource> sources) {
        return new PreventionArticle(a.slug(), a.category(), a.title(), a.summary(), a.sections(), sources,
                a.reviewedAt());
    }

    private static PreventionArticle withSections(PreventionArticle a, List<PreventionSection> sections) {
        return new PreventionArticle(a.slug(), a.category(), a.title(), a.summary(), sections, a.sources(),
                a.reviewedAt());
    }

    private static PreventionArticle withTitle(PreventionArticle a, String title) {
        return new PreventionArticle(a.slug(), a.category(), title, a.summary(), a.sections(), a.sources(),
                a.reviewedAt());
    }

    private static PreventionArticle withSummary(PreventionArticle a, String summary) {
        return new PreventionArticle(a.slug(), a.category(), a.title(), summary, a.sections(), a.sources(),
                a.reviewedAt());
    }

    private static PreventionArticle withReviewedAt(PreventionArticle a, String reviewedAt) {
        return new PreventionArticle(a.slug(), a.category(), a.title(), a.summary(), a.sections(), a.sources(),
                reviewedAt);
    }
}
