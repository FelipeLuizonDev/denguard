package com.denguard.prevention.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Regras do pacote de conteúdo de prevenção (T1.13): fonte oficial nos artigos de saúde, datas não futuras,
 * texto puro e limites de tamanho. Devolve todos os problemas juntos, para a subida da aplicação explicar tudo
 * de uma vez.
 */
public final class PreventionContentValidator {

    /** Formato do {@code slug}: minúsculas e dígitos separados por hífen. */
    public static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    public static final int MAX_SLUG = 60;

    static final int MAX_TITLE = 120;
    static final int MAX_SUMMARY = 300;
    static final int MAX_SECTIONS = 6;
    static final int MAX_HEADING = 120;
    static final int MAX_PARAGRAPHS = 6;
    static final int MAX_PARAGRAPH = 800;
    static final int MAX_ITEMS = 12;
    static final int MAX_ITEM = 200;
    static final int MAX_SOURCES = 5;
    static final int MAX_SOURCE_TEXT = 200;

    /** Domínios aceitos como fonte oficial: Ministério da Saúde (gov.br), OPAS e OMS. */
    static final List<String> OFFICIAL_DOMAINS = List.of("gov.br", "paho.org", "who.int");

    private PreventionContentValidator() {
    }

    /**
     * Confere o pacote inteiro.
     *
     * @param expectedVersion versão configurada, que também é o nome do arquivo
     * @param today data de hoje, pelo {@code Clock}, para recusar datas futuras
     * @return problemas no formato {@code <slug>.<campo>: <mensagem>}; vazio quando o pacote é válido
     */
    public static List<String> validate(PreventionContent content, String expectedVersion, LocalDate today) {
        List<String> problems = new ArrayList<>();
        if (!expectedVersion.equals(content.contentVersion())) {
            problems.add("contentVersion: deve ser " + expectedVersion + ", o nome do arquivo");
        }
        if (content.articles().isEmpty()) {
            problems.add("articles: o pacote precisa de ao menos um artigo");
        }
        Set<String> slugs = new HashSet<>();
        for (int index = 0; index < content.articles().size(); index++) {
            PreventionArticle article = content.articles().get(index);
            String label = isBlank(article.slug()) ? "articles[" + index + "]" : article.slug();
            new ArticleCheck(label, problems, today).check(article, slugs);
        }
        return problems;
    }

    /** Problemas de um artigo, prefixados pelo rótulo dele. */
    private record ArticleCheck(String label, List<String> problems, LocalDate today) {

        void check(PreventionArticle article, Set<String> slugs) {
            checkSlug(article.slug(), slugs);
            if (article.category() == null) {
                add("category", "obrigatória: HEALTH ou PLATFORM");
            }
            text("title", article.title(), MAX_TITLE);
            text("summary", article.summary(), MAX_SUMMARY);
            date("reviewedAt", article.reviewedAt());
            checkSections(article.sections());
            checkSources(article);
        }

        private void checkSlug(String slug, Set<String> slugs) {
            if (isBlank(slug)) {
                add("slug", "obrigatório");
                return;
            }
            if (slug.length() > MAX_SLUG || !SLUG.matcher(slug).matches()) {
                add("slug", "use até " + MAX_SLUG + " caracteres: minúsculas e dígitos separados por hífen");
            }
            if (!slugs.add(slug)) {
                add("slug", "repetido no pacote");
            }
        }

        private void checkSections(List<PreventionSection> sections) {
            if (sections.isEmpty() || sections.size() > MAX_SECTIONS) {
                add("sections", "de 1 a " + MAX_SECTIONS + " seções");
            }
            for (int index = 0; index < sections.size(); index++) {
                PreventionSection section = sections.get(index);
                String field = "sections[" + index + "]";
                if (section == null) {
                    add(field, "seção vazia");
                    continue;
                }
                text(field + ".heading", section.heading(), MAX_HEADING);
                if (section.paragraphs().isEmpty() && section.items().isEmpty()) {
                    add(field, "precisa de ao menos um parágrafo ou item");
                }
                if (section.paragraphs().size() > MAX_PARAGRAPHS) {
                    add(field + ".paragraphs", "até " + MAX_PARAGRAPHS + " parágrafos");
                }
                if (section.items().size() > MAX_ITEMS) {
                    add(field + ".items", "até " + MAX_ITEMS + " itens");
                }
                for (int line = 0; line < section.paragraphs().size(); line++) {
                    text(field + ".paragraphs[" + line + "]", section.paragraphs().get(line), MAX_PARAGRAPH);
                }
                for (int line = 0; line < section.items().size(); line++) {
                    text(field + ".items[" + line + "]", section.items().get(line), MAX_ITEM);
                }
            }
        }

        private void checkSources(PreventionArticle article) {
            List<PreventionSource> sources = article.sources();
            if (sources.isEmpty() || sources.size() > MAX_SOURCES) {
                add("sources", "de 1 a " + MAX_SOURCES + " fontes");
            }
            boolean health = article.category() == PreventionCategory.HEALTH;
            boolean official = false;
            for (int index = 0; index < sources.size(); index++) {
                PreventionSource source = sources.get(index);
                String field = "sources[" + index + "]";
                if (source == null) {
                    add(field, "fonte vazia");
                    continue;
                }
                text(field + ".title", source.title(), MAX_SOURCE_TEXT);
                text(field + ".publisher", source.publisher(), MAX_SOURCE_TEXT);
                date(field + ".accessedAt", source.accessedAt());
                if (isBlank(source.url())) {
                    if (health) {
                        add(field + ".url", "obrigatória em artigo de saúde");
                    }
                    continue;
                }
                URI uri = https(field + ".url", source.url());
                official |= uri != null && isOfficial(uri.getHost());
            }
            if (health && !sources.isEmpty() && !official) {
                add("sources", "artigo de saúde precisa de ao menos uma fonte oficial (gov.br, paho.org ou "
                        + "who.int) em https");
            }
        }

        private URI https(String field, String url) {
            try {
                URI uri = new URI(url);
                if ("https".equals(uri.getScheme()) && uri.getHost() != null) {
                    return uri;
                }
            } catch (URISyntaxException e) {
                // cai na mensagem abaixo
            }
            add(field, "deve ser um endereço completo que use https");
            return null;
        }

        private void text(String field, String value, int max) {
            if (isBlank(value)) {
                add(field, "obrigatório");
                return;
            }
            if (value.length() > max) {
                add(field, "até " + max + " caracteres");
            }
            if (value.indexOf('<') >= 0 || value.indexOf('>') >= 0) {
                add(field, "texto puro: não use < ou >");
            }
        }

        private void date(String field, String value) {
            if (isBlank(value)) {
                add(field, "obrigatória, no formato AAAA-MM-DD");
                return;
            }
            try {
                if (LocalDate.parse(value).isAfter(today)) {
                    add(field, "não pode ser futura");
                }
            } catch (DateTimeParseException e) {
                add(field, "use o formato AAAA-MM-DD");
            }
        }

        private void add(String field, String message) {
            problems.add(label + "." + field + ": " + message);
        }
    }

    private static boolean isOfficial(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return OFFICIAL_DOMAINS.stream()
                .anyMatch(domain -> normalized.equals(domain) || normalized.endsWith("." + domain));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
