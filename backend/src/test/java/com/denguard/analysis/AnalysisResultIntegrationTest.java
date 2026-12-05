package com.denguard.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Resultado, falha e lease do worker (T1.10, SCN-RF09-12 a 16, SCN-RNF14-1 e 2). O teste faz o papel do worker.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class AnalysisResultIntegrationTest {

    private static final String WORKER_KEY_HEADER = "X-Worker-Key";
    private static final String LEASE_HEADER = "X-Lease-Token";
    private static final UUID SOUTHWEST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant NOW = MutableClockConfiguration.START;
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final String JUSTIFICATION = "Três denúncias recentes, todas ainda abertas, na mesma região.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private MutableClock clock;

    @Value("${denguard.analysis.worker-key}")
    private String workerKey;

    private String agentToken;
    private UUID agentId;
    private UUID authorId;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        clock.set(NOW);
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        api.register("Pessoa Teste", "resultado.agente@exemplo.dev", "senha-forte-123");
        api.register("Hermengarda Tubaína", "hermengarda.resultado@exemplo.dev", "senha-forte-123");
        jdbcTemplate.update("UPDATE users SET role = 'AGENT' WHERE email = 'resultado.agente@exemplo.dev'");
        agentToken = api.token("resultado.agente@exemplo.dev", "senha-forte-123");
        agentId = userId("resultado.agente@exemplo.dev");
        authorId = userId("hermengarda.resultado@exemplo.dev");
    }

    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM ai_analyses");
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf09_12_validResultCompletesTheJobAndTheAgentSeesIt() throws Exception {
        UUID job = jobWithReports(3);
        String lease = leaseOf(claim());
        clock.set(NOW.plusSeconds(70));

        result(job, lease, validResult("MODERATE", 3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT status, model, prompt_version, generated_at, completed_at, lease_token
                FROM ai_analyses WHERE id = ?
                """, job);
        assertThat(row).containsEntry("status", "COMPLETED")
                .containsEntry("model", "qwen3:4b")
                .containsEntry("prompt_version", "v1")
                .containsEntry("lease_token", null);
        assertThat(((Timestamp) row.get("generated_at")).toInstant()).isEqualTo(NOW.plusSeconds(70));
        assertThat(((Timestamp) row.get("completed_at")).toInstant()).isEqualTo(NOW.plusSeconds(70));

        agentGet(job)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").value("2026-12-04T13:01:10Z"))
                .andExpect(jsonPath("$.result.level").value("MODERATE"))
                .andExpect(jsonPath("$.result.justification").value(JUSTIFICATION))
                .andExpect(jsonPath("$.result.evidence[0].sourceId").value("current.total"))
                .andExpect(jsonPath("$.result.evidence[0].value").value(3))
                .andExpect(jsonPath("$.result.limitations[0]").isNotEmpty())
                .andExpect(jsonPath("$.result.generatedAt").value("2026-12-04T13:01:10Z"))
                .andExpect(jsonPath("$.result.model").value("qwen3:4b"))
                .andExpect(jsonPath("$.result.promptVersion").value("v1"))
                .andExpect(jsonPath("$.failure").doesNotExist());
    }

    @Test
    void scn_rf09_13_invalidResultReturnsAllFieldsAndKeepsTheJobRunning() throws Exception {
        UUID job = jobWithReports(3);
        String lease = leaseOf(claim());
        String body = """
                {
                  "level": "EXTREME",
                  "justification": "  ",
                  "evidence": [
                    {"indicator": "Inventado", "value": 1, "sourceId": "made.up"},
                    {"indicator": "Denúncias na janela", "value": 99, "sourceId": "current.total"}
                  ],
                  "limitations": [],
                  "recommendations": ["a", "b", "c", "d", "e", "f"],
                  "model": "qwen3:4b",
                  "promptVersion": "v1",
                  "confidence": 0.93
                }
                """;

        result(job, lease, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.level").isNotEmpty())
                .andExpect(jsonPath("$.fields.justification").isNotEmpty())
                .andExpect(jsonPath("$.fields['evidence[0].sourceId']").isNotEmpty())
                .andExpect(jsonPath("$.fields['evidence[1].value']").isNotEmpty())
                .andExpect(jsonPath("$.fields.limitations").isNotEmpty())
                .andExpect(jsonPath("$.fields.recommendations").isNotEmpty())
                .andExpect(jsonPath("$.fields.confidence").value("campo não previsto no contrato"));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, result IS NULL AS empty FROM ai_analyses WHERE id = ?", job);
        assertThat(row).containsEntry("status", "RUNNING").containsEntry("empty", true);
        result(job, lease, validResult("LOW", 3)).andExpect(status().isOk());
    }

    @Test
    void scn_rf09_14_belowMinimumOnlyInsufficientIsAccepted() throws Exception {
        UUID job = jobWithReports(2);
        String lease = leaseOf(claim());

        result(job, lease, validResult("HIGH", 2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.level").isNotEmpty());

        String insufficient = """
                {"level": "INSUFFICIENT", "justification": "Poucas denúncias para avaliar a região.",
                 "evidence": [], "limitations": ["Ausência de denúncia não prova ausência de risco."],
                 "recommendations": [], "model": "qwen3:4b", "promptVersion": "v1"}
                """;
        result(job, lease, insufficient).andExpect(status().isOk());
        agentGet(job)
                .andExpect(jsonPath("$.result.level").value("INSUFFICIENT"))
                .andExpect(jsonPath("$.result.evidence").isEmpty());
    }

    @Test
    void scn_rf09_15_writesRequireTheCurrentLeaseAndRunningJob() throws Exception {
        UUID job = jobWithReports(3);
        String oldLease = leaseOf(claim());

        clock.set(NOW.plus(LEASE));
        result(job, oldLease, validResult("LOW", 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_LEASE_CONFLICT"));
        failure(job, oldLease, failureBody("TIMEOUT", true)).andExpect(status().isConflict());

        String newLease = leaseOf(claim());
        result(job, oldLease, validResult("LOW", 3)).andExpect(status().isConflict());
        failure(job, oldLease, failureBody("TIMEOUT", true)).andExpect(status().isConflict());
        result(job, null, validResult("LOW", 3)).andExpect(status().isConflict());
        assertThat(statusOf(job)).isEqualTo("RUNNING");

        result(job, newLease, validResult("LOW", 3)).andExpect(status().isOk());
        result(job, newLease, validResult("HIGH", 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_LEASE_CONFLICT"));
        failure(job, newLease, failureBody("WORKER_ERROR", false)).andExpect(status().isConflict());
        agentGet(job).andExpect(jsonPath("$.result.level").value("LOW"));

        result(UUID.randomUUID(), newLease, validResult("LOW", 3))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_FOUND"));
    }

    @Test
    void scn_rnf14_1_retryableFailureRequeuesUntilAttemptsRunOut() throws Exception {
        UUID job = jobWithReports(0);

        String lease = leaseOf(claim());
        failure(job, lease, "{\"code\": \"BOGUS\", \"message\": \"\", \"retryable\": null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.code").isNotEmpty())
                .andExpect(jsonPath("$.fields.message").isNotEmpty())
                .andExpect(jsonPath("$.fields.retryable").isNotEmpty());
        assertThat(statusOf(job)).isEqualTo("RUNNING");

        failure(job, lease, failureBody("MODEL_UNAVAILABLE", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, lease_token, lease_expires_at, failure_code FROM ai_analyses WHERE id = ?", job);
        assertThat(row).containsEntry("status", "PENDING").containsEntry("lease_token", null)
                .containsEntry("lease_expires_at", null).containsEntry("failure_code", null);

        lease = leaseOf(claim(job).andExpect(jsonPath("$.attempt").value(2)));
        failure(job, lease, failureBody("TIMEOUT", true)).andExpect(jsonPath("$.status").value("PENDING"));
        lease = leaseOf(claim(job).andExpect(jsonPath("$.attempt").value(3)));
        failure(job, lease, failureBody("TIMEOUT", true)).andExpect(jsonPath("$.status").value("FAILED"));
        claim().andExpect(status().isNoContent());

        agentGet(job)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(3))
                .andExpect(jsonPath("$.failure.code").value("TIMEOUT"))
                .andExpect(jsonPath("$.failure.message").value("O modelo não respondeu a tempo."))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    @Test
    void scn_rnf14_1_nonRetryableFailureEndsTheJobAtOnce() throws Exception {
        UUID job = jobWithReports(0);
        String lease = leaseOf(claim());

        failure(job, lease, failureBody("INVALID_OUTPUT", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        agentGet(job)
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.failure.code").value("INVALID_OUTPUT"))
                .andExpect(jsonPath("$.completedAt").value("2026-12-04T13:00:00Z"));
        claim().andExpect(status().isNoContent());
    }

    @Test
    void scn_rnf14_2_expiredLeaseIsRetakenAndFailsWhenAttemptsRunOut() throws Exception {
        UUID job = jobWithReports(0);
        String first = leaseOf(claim().andExpect(jsonPath("$.attempt").value(1)));

        clock.set(NOW.plus(LEASE).minusSeconds(1));
        claim().andExpect(status().isNoContent());

        clock.set(NOW.plus(LEASE));
        ResultActions second = claim()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(job.toString()))
                .andExpect(jsonPath("$.attempt").value(2))
                .andExpect(jsonPath("$.leaseExpiresAt").value("2026-12-04T13:10:00Z"));
        assertThat(leaseOf(second)).isNotEqualTo(first);

        clock.set(NOW.plus(LEASE.multipliedBy(2)));
        claim().andExpect(jsonPath("$.attempt").value(3));

        clock.set(NOW.plus(LEASE.multipliedBy(3)));
        claim().andExpect(status().isNoContent());

        agentGet(job)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(3))
                .andExpect(jsonPath("$.completedAt").value("2026-12-04T13:15:00Z"))
                .andExpect(jsonPath("$.failure.code").value("LEASE_EXPIRED"))
                .andExpect(jsonPath("$.failure.message").isNotEmpty());
    }

    @Test
    void scn_rf09_16_logsCarryNoKeyLeaseJustificationOrSnapshot(CapturedOutput output) throws Exception {
        insertReport(NOW.minus(Duration.ofDays(1)));
        insertReport(NOW.minus(Duration.ofDays(2)));
        insertReport(NOW.minus(Duration.ofDays(3)));
        String created = mockMvc.perform(MockMvcRequestBuilders.post("/api/analyses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regionId\": \"" + SOUTHWEST + "\", \"windowDays\": 7}"))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        UUID job = UUID.fromString(JsonPath.read(created, "$.id"));

        String lease = leaseOf(claim());
        result(job, lease, validResult("MODERATE", 3)).andExpect(status().isOk());

        UUID other = insertJob(NOW);
        String otherLease = leaseOf(claim());
        failure(other, otherLease, failureBody("WORKER_ERROR", false)).andExpect(status().isOk());

        String logs = output.getAll();
        assertThat(logs).contains(job.toString()).contains(other.toString());
        assertThat(logs).doesNotContain(workerKey)
                .doesNotContain(lease)
                .doesNotContain(otherLease)
                .doesNotContain(JUSTIFICATION)
                .doesNotContain("current.total")
                .doesNotContain("O modelo não respondeu a tempo.");
    }

    private UUID jobWithReports(int reports) {
        for (int i = 0; i < reports; i++) {
            insertReport(NOW.minus(Duration.ofDays(i + 1)));
        }
        return insertJob(NOW);
    }

    private String validResult(String level, int total) {
        return """
                {"level": "%s", "justification": "%s",
                 "evidence": [{"indicator": "Denúncias na janela", "value": %d, "sourceId": "current.total"}],
                 "limitations": ["Classificação experimental baseada só em denúncias."],
                 "recommendations": ["Priorizar a vistoria das denúncias abertas."],
                 "model": "qwen3:4b", "promptVersion": "v1"}
                """.formatted(level, JUSTIFICATION, total);
    }

    private static String failureBody(String code, boolean retryable) {
        return "{\"code\": \"" + code + "\", \"message\": \"O modelo não respondeu a tempo.\", \"retryable\": "
                + retryable + "}";
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private String statusOf(UUID job) {
        return jdbcTemplate.queryForObject("SELECT status FROM ai_analyses WHERE id = ?", String.class, job);
    }

    private UUID insertJob(Instant requestedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_analyses (id, region_id, requested_by, window_days, window_start, window_end, status,
                                         attempts, requested_at)
                VALUES (?, ?, ?, 7, ?, ?, 'PENDING', 0, ?)
                """, id, SOUTHWEST, agentId, Timestamp.from(requestedAt.minus(Duration.ofDays(7))),
                Timestamp.from(requestedAt), Timestamp.from(requestedAt));
        return id;
    }

    private void insertReport(Instant createdAt) {
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, 'Pneus acumulando água no quintal.', -22.7391, -47.3312, 'REGISTERED', ?, ?, ?, 0)
                """, UUID.randomUUID(), UUID.randomUUID(), authorId, SOUTHWEST, UUID.randomUUID() + ".jpg",
                Timestamp.from(createdAt), Timestamp.from(createdAt));
    }

    private ResultActions claim() throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                .header(WORKER_KEY_HEADER, workerKey));
    }

    /** Claim que precisa devolver o job esperado (o único na fila). */
    private ResultActions claim(UUID job) throws Exception {
        return claim().andExpect(status().isOk()).andExpect(jsonPath("$.id").value(job.toString()));
    }

    private ResultActions result(UUID job, String lease, String body) throws Exception {
        return workerPost(job, "result", lease, body);
    }

    private ResultActions failure(UUID job, String lease, String body) throws Exception {
        return workerPost(job, "failure", lease, body);
    }

    private ResultActions workerPost(UUID job, String action, String lease, String body) throws Exception {
        var request = MockMvcRequestBuilders.post("/api/internal/analyses/" + job + "/" + action)
                .header(WORKER_KEY_HEADER, workerKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (lease != null) {
            request.header(LEASE_HEADER, lease);
        }
        return mockMvc.perform(request);
    }

    private ResultActions agentGet(UUID job) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/analyses/" + job)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken));
    }

    private static String leaseOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.leaseToken");
    }
}
