package com.denguard.config;

import com.denguard.user.domain.Emails;
import com.denguard.user.domain.PasswordPolicy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuração própria do Denguard ({@code denguard.*}), validada na subida:
 * configuração inválida impede a aplicação de iniciar.
 */
@Validated
@ConfigurationProperties("denguard")
public record DenguardProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Storage storage,
        @Valid @NotNull Cors cors,
        @Valid @NotNull PurposeTerm purposeTerm,
        Bootstrap bootstrap,
        Analysis analysis,
        Prevention prevention) {

    public DenguardProperties {
        bootstrap = bootstrap == null ? new Bootstrap(null) : bootstrap;
        analysis = analysis == null ? new Analysis(null, null, null, null) : analysis;
        prevention = prevention == null ? new Prevention(null) : prevention;
    }

    /** Tamanho mínimo do segredo HS256 (ADR 0004). */
    public static final int MIN_SECRET_LENGTH = 32;

    /**
     * Parâmetros do JWT. O segredo é conferido no construtor, e não por Bean Validation,
     * porque a mensagem de Bean Validation inclui o valor rejeitado.
     */
    public record Jwt(String secret, @NotBlank String issuer, @NotBlank String audience, @NotNull Duration ttl) {

        public Jwt {
            if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
                throw new IllegalArgumentException(
                        "denguard.jwt.secret é obrigatória e deve ter ao menos " + MIN_SECRET_LENGTH + " caracteres");
            }
        }

        @AssertTrue(message = "deve ser uma duração positiva")
        public boolean isTtlPositive() {
            return ttl == null || ttl.isPositive();
        }

        /** Nunca expõe o segredo em logs (CLAUDE.md §8.4). */
        @Override
        public String toString() {
            return "Jwt[secret=***, issuer=" + issuer + ", audience=" + audience + ", ttl=" + ttl + "]";
        }
    }

    /** Pasta das fotos. */
    public record Storage(@NotBlank String dir) {
    }

    /**
     * Versão vigente do termo de finalidade (RNF09). Cabe na coluna users.purpose_term_version
     * e também é o nome do arquivo do texto, por isso só aceita letras, dígitos, ponto, hífen e sublinhado.
     */
    public record PurposeTerm(@NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,29}$",
            message = "deve ter até 30 caracteres: letras, dígitos, ponto, hífen ou sublinhado") String version) {
    }

    /** Dados criados na subida da API. */
    public record Bootstrap(Agent agent) {

        public Bootstrap {
            agent = agent == null ? new Agent(null, null) : agent;
        }

        /**
         * Conta de agente inicial (T1.03): e-mail vazio desliga a criação. A validação fica no construtor,
         * e não em Bean Validation, para a mensagem de erro nunca trazer o valor rejeitado.
         */
        public record Agent(String email, String password) {

            public Agent {
                email = email == null || email.isBlank() ? null : email.strip();
                password = password == null || password.isEmpty() ? null : password;
                if (email != null) {
                    if (!Emails.hasValidFormat(Emails.normalize(email))
                            || Emails.normalize(email).length() > Emails.MAX_LENGTH) {
                        throw new IllegalArgumentException("denguard.bootstrap.agent.email deve ser um e-mail válido");
                    }
                    if (password == null) {
                        throw new IllegalArgumentException(
                                "denguard.bootstrap.agent.password é obrigatória quando o e-mail está preenchido");
                    }
                    if (PasswordPolicy.violation(password, Emails.normalize(email)).isPresent()) {
                        throw new IllegalArgumentException("denguard.bootstrap.agent.password deve ter de "
                                + PasswordPolicy.MIN_LENGTH + " a " + PasswordPolicy.MAX_LENGTH
                                + " caracteres (até 72 bytes) e ser diferente do e-mail");
                    }
                }
            }

            /** Indica se a conta deve ser criada. */
            public boolean enabled() {
                return email != null;
            }

            /** Nunca expõe e-mail nem senha em logs (CLAUDE.md §8.4). */
            @Override
            public String toString() {
                return "Agent[enabled=" + enabled() + ", email=***, password=***]";
            }
        }
    }

    /**
     * Jobs de análise de IA (T1.10, ADR 0006). Valores ausentes usam o padrão. A conferência fica no construtor,
     * e não em Bean Validation, para a mensagem de erro nunca trazer a chave do worker.
     *
     * @param leaseDuration tempo que o worker tem para concluir o job depois do claim (padrão 5 min)
     * @param maxAttempts tentativas antes de o job virar {@code FAILED} (padrão 3)
     * @param minReports mínimo de denúncias na janela para aceitar nível diferente de {@code INSUFFICIENT}
     *        (padrão 3)
     * @param workerKey chave do worker em {@code X-Worker-Key}; vazia fecha {@code /api/internal/**}
     */
    public record Analysis(Duration leaseDuration, Integer maxAttempts, Integer minReports, String workerKey) {

        /** Tamanho mínimo da chave do worker. */
        public static final int MIN_WORKER_KEY_LENGTH = 32;

        public Analysis {
            leaseDuration = leaseDuration == null ? Duration.ofMinutes(5) : leaseDuration;
            maxAttempts = maxAttempts == null ? 3 : maxAttempts;
            minReports = minReports == null ? 3 : minReports;
            workerKey = workerKey == null || workerKey.isEmpty() ? null : workerKey;
            if (!leaseDuration.isPositive()) {
                throw new IllegalArgumentException("denguard.analysis.lease-duration deve ser uma duração positiva");
            }
            if (maxAttempts < 1) {
                throw new IllegalArgumentException("denguard.analysis.max-attempts deve ser ao menos 1");
            }
            if (minReports < 0) {
                throw new IllegalArgumentException("denguard.analysis.min-reports não pode ser negativo");
            }
            if (workerKey != null && workerKey.length() < MIN_WORKER_KEY_LENGTH) {
                throw new IllegalArgumentException("denguard.analysis.worker-key deve ter ao menos "
                        + MIN_WORKER_KEY_LENGTH + " caracteres");
            }
        }

        /** Indica se o worker pode se autenticar. */
        public boolean workerKeyConfigured() {
            return workerKey != null;
        }

        /** Nunca expõe a chave do worker em logs (CLAUDE.md §8.4). */
        @Override
        public String toString() {
            return "Analysis[leaseDuration=" + leaseDuration + ", maxAttempts=" + maxAttempts + ", minReports="
                    + minReports + ", workerKey=" + (workerKeyConfigured() ? "***" : "<vazia>") + "]";
        }
    }

    /**
     * Conteúdo de prevenção (RF12). A versão também é o nome do pacote em {@code prevention/<versão>.json},
     * por isso só aceita letras, dígitos, ponto, hífen e sublinhado. Ausente, usa {@link #DEFAULT_VERSION}.
     */
    public record Prevention(String contentVersion) {

        /** Pacote publicado com a T1.13. */
        public static final String DEFAULT_VERSION = "2026-12-v1";

        public Prevention {
            contentVersion = contentVersion == null || contentVersion.isBlank() ? DEFAULT_VERSION : contentVersion;
            if (!contentVersion.matches("^[A-Za-z0-9][A-Za-z0-9._-]{0,29}$")) {
                throw new IllegalArgumentException("denguard.prevention.content-version deve ter até 30 caracteres: "
                        + "letras, dígitos, ponto, hífen ou sublinhado");
            }
        }
    }

    /** Origens permitidas no CORS: esquema, host e porta, sem curinga. */
    public record Cors(List<@Pattern(regexp = "^https?://[A-Za-z0-9.-]+(:\\d{1,5})?$",
            message = "deve ser uma origem http(s)://host[:porta] sem curinga") String> allowedOrigins) {

        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
