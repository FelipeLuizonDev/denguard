package com.denguard.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * A aplicação não sobe com configuração inválida e não expõe o segredo ao falhar (T0.02).
 */
class DenguardPropertiesTest {

    private static final String SHORT_SECRET = "segredo-curto-XYZ";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesOnlyConfig.class)
            .withPropertyValues(
                    "denguard.jwt.issuer=denguard-api",
                    "denguard.jwt.audience=denguard-clients",
                    "denguard.jwt.ttl=30m",
                    "denguard.storage.dir=./uploads",
                    "denguard.cors.allowed-origins=http://localhost:4200",
                    "denguard.purpose-term.version=2026-12-v1");

    @Test
    void validConfigurationIsBound() {
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32)).run(context -> {
            assertThat(context).hasNotFailed();
            DenguardProperties properties = context.getBean(DenguardProperties.class);
            assertThat(properties.jwt().ttl()).isEqualTo(Duration.ofMinutes(30));
            assertThat(properties.cors().allowedOrigins()).containsExactly("http://localhost:4200");
            assertThat(properties.jwt().toString()).doesNotContain("s".repeat(32));
        });
    }

    @Test
    void scn_rnf16_7_missingOrShortJwtSecretPreventsStartupWithoutLeakingIt() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(failureMessages(context.getStartupFailure())).contains("denguard.jwt.secret");
        });

        runner.withPropertyValues("denguard.jwt.secret=" + SHORT_SECRET).run(context -> {
            assertThat(context).hasFailed();
            String messages = failureMessages(context.getStartupFailure());
            assertThat(messages).contains("denguard.jwt.secret").doesNotContain(SHORT_SECRET);
        });
    }

    @Test
    void scn_rnf16_9_wildcardCorsOriginIsRejected() {
        runner.withPropertyValues(
                        "denguard.jwt.secret=" + "s".repeat(32),
                        "denguard.cors.allowed-origins=*")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void scn_rf01_9_purposeTermVersionMustBeShortSafeAndPresent() {
        String secret = "denguard.jwt.secret=" + "s".repeat(32);

        runner.withPropertyValues(secret).run(context ->
                assertThat(context.getBean(DenguardProperties.class).purposeTerm().version())
                        .isEqualTo("2026-12-v1"));
        runner.withPropertyValues(secret, "denguard.purpose-term.version=")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues(secret, "denguard.purpose-term.version=" + "v".repeat(31))
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues(secret, "denguard.purpose-term.version=../segredo")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void scn_rnf04_13_emptyBootstrapAgentIsDisabled() {
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32),
                        "denguard.bootstrap.agent.email=", "denguard.bootstrap.agent.password=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(DenguardProperties.class).bootstrap().agent().enabled()).isFalse();
                });
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32)).run(context ->
                assertThat(context.getBean(DenguardProperties.class).bootstrap().agent().enabled()).isFalse());
    }

    @Test
    void scn_rnf04_15_invalidBootstrapAgentPreventsStartupWithoutLeakingValues() {
        String secret = "denguard.jwt.secret=" + "s".repeat(32);
        String email = "agente.secreto@exemplo.dev";
        String password = "senha-do-agente-321";

        runner.withPropertyValues(secret, "denguard.bootstrap.agent.email=" + email).run(context -> {
            assertThat(context).hasFailed();
            assertThat(failureMessages(context.getStartupFailure()))
                    .contains("denguard.bootstrap.agent.password").doesNotContain(email);
        });
        runner.withPropertyValues(secret, "denguard.bootstrap.agent.email=nao-e-email",
                "denguard.bootstrap.agent.password=" + password).run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(failureMessages(context.getStartupFailure()))
                            .contains("denguard.bootstrap.agent.email").doesNotContain("nao-e-email", password);
                });
        runner.withPropertyValues(secret, "denguard.bootstrap.agent.email=" + email,
                "denguard.bootstrap.agent.password=curta1").run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(failureMessages(context.getStartupFailure()))
                            .contains("denguard.bootstrap.agent.password").doesNotContain(email, "curta1");
                });
    }

    @Test
    void scn_rnf04_16_bootstrapAgentToStringHidesCredentials() {
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32),
                        "denguard.bootstrap.agent.email=agente.secreto@exemplo.dev",
                        "denguard.bootstrap.agent.password=senha-do-agente-321")
                .run(context -> {
                    var agent = context.getBean(DenguardProperties.class).bootstrap().agent();
                    assertThat(agent.enabled()).isTrue();
                    assertThat(agent.toString()).doesNotContain("agente.secreto", "senha-do-agente-321");
                });
    }

    @Test
    void scn_rf09_17_analysisDefaultsApplyWhenAbsent() {
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32)).run(context -> {
            assertThat(context).hasNotFailed();
            DenguardProperties.Analysis analysis = context.getBean(DenguardProperties.class).analysis();
            assertThat(analysis.leaseDuration()).isEqualTo(Duration.ofMinutes(5));
            assertThat(analysis.maxAttempts()).isEqualTo(3);
            assertThat(analysis.minReports()).isEqualTo(3);
            assertThat(analysis.workerKeyConfigured()).isFalse();
        });
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32), "denguard.analysis.worker-key=")
                .run(context -> assertThat(context.getBean(DenguardProperties.class).analysis()
                        .workerKeyConfigured()).isFalse());
    }

    @Test
    void scn_rf09_17_invalidAnalysisSettingsPreventStartupWithoutLeakingTheKey() {
        String secret = "denguard.jwt.secret=" + "s".repeat(32);
        String shortKey = "chave-curta-do-worker";

        runner.withPropertyValues(secret, "denguard.analysis.worker-key=" + shortKey).run(context -> {
            assertThat(context).hasFailed();
            assertThat(failureMessages(context.getStartupFailure()))
                    .contains("denguard.analysis.worker-key").doesNotContain(shortKey);
        });
        runner.withPropertyValues(secret, "denguard.analysis.max-attempts=0")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues(secret, "denguard.analysis.lease-duration=0s")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues(secret, "denguard.analysis.min-reports=-1")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void scn_rf09_17_workerKeyIsHiddenFromToString() {
        String key = "k".repeat(40);
        runner.withPropertyValues("denguard.jwt.secret=" + "s".repeat(32), "denguard.analysis.worker-key=" + key)
                .run(context -> {
                    DenguardProperties.Analysis analysis = context.getBean(DenguardProperties.class).analysis();
                    assertThat(analysis.workerKeyConfigured()).isTrue();
                    assertThat(analysis.toString()).doesNotContain(key);
                    assertThat(context.getBean(DenguardProperties.class).toString()).doesNotContain(key);
                });
    }

    /** Junta as mensagens de toda a cadeia de causas da falha de subida. */
    private static String failureMessages(Throwable failure) {
        List<String> messages = new ArrayList<>();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            messages.add(String.valueOf(current.getMessage()));
        }
        return String.join("\n", messages);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(DenguardProperties.class)
    static class PropertiesOnlyConfig {
    }
}
