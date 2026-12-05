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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Claim atômico, snapshot congelado e ferramentas do worker (T1.10, SCN-RF09-7 a 11 e 15 nas ferramentas).
 * Os jobs e as denúncias entram direto no banco, com datas controladas.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class AnalysisClaimIntegrationTest {

    private static final String WORKER_KEY_HEADER = "X-Worker-Key";
    private static final String LEASE_HEADER = "X-Lease-Token";
    private static final UUID SOUTHWEST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID NORTHWEST = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final Instant NOW = MutableClockConfiguration.START;
    private static final String DESCRIPTION = "Piscina abandonada no sítio do Zé Pimpolho.";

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
        api.register("Pessoa Teste", "claim.agente@exemplo.dev", "senha-forte-123");
        api.register("Hermengarda Tubaína", "hermengarda.claim@exemplo.dev", "senha-forte-123");
        jdbcTemplate.update("UPDATE users SET role = 'AGENT' WHERE email = 'claim.agente@exemplo.dev'");
        agentToken = api.token("claim.agente@exemplo.dev", "senha-forte-123");
        agentId = userId("claim.agente@exemplo.dev");
        authorId = userId("hermengarda.claim@exemplo.dev");
    }

    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM ai_analyses");
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf09_7_claimTakesOldestPendingJobAndFreezesSnapshot() throws Exception {
        UUID newer = insertJob(NORTHWEST, 7, NOW.minus(Duration.ofMinutes(1)));
        UUID older = insertJob(SOUTHWEST, 30, NOW.minus(Duration.ofMinutes(2)));

        claim().andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(older.toString()))
                .andExpect(jsonPath("$.leaseToken").isNotEmpty())
                .andExpect(jsonPath("$.leaseExpiresAt").value("2026-12-04T13:05:00Z"))
                .andExpect(jsonPath("$.attempt").value(1))
                .andExpect(jsonPath("$.region.id").value(SOUTHWEST.toString()))
                .andExpect(jsonPath("$.region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.windowDays").value(30))
                .andExpect(jsonPath("$.windowStart").value("2026-11-04T12:58:00Z"))
                .andExpect(jsonPath("$.windowEnd").value("2026-12-04T12:58:00Z"));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, attempts, data_snapshot IS NOT NULL AS frozen FROM ai_analyses WHERE id = ?", older);
        assertThat(row).containsEntry("status", "RUNNING").containsEntry("attempts", 1).containsEntry("frozen", true);

        claim().andExpect(status().isOk()).andExpect(jsonPath("$.id").value(newer.toString()));
        claim().andExpect(status().isNoContent());
    }

    @Test
    void scn_rf09_8_simultaneousClaimsNeverShareAJob() throws Exception {
        for (int round = 0; round < 5; round++) {
            jdbcTemplate.update("DELETE FROM ai_analyses");
            UUID job = insertJob(SOUTHWEST, 7, NOW.minus(Duration.ofMinutes(1)));
            CyclicBarrier start = new CyclicBarrier(3);
            Callable<Integer> call = () -> {
                start.await(10, TimeUnit.SECONDS);
                return claim().andReturn().getResponse().getStatus();
            };
            ExecutorService pool = Executors.newFixedThreadPool(3);
            try {
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> future : pool.invokeAll(List.of(call, call, call))) {
                    statuses.add(future.get(30, TimeUnit.SECONDS));
                }
                assertThat(statuses).containsExactlyInAnyOrder(200, 204, 204);
            } finally {
                pool.shutdownNow();
            }
            assertThat(jdbcTemplate.queryForObject("SELECT attempts FROM ai_analyses WHERE id = ?", Integer.class,
                    job)).isEqualTo(1);
        }
    }

    @Test
    void scn_rf09_9_snapshotCountsOnlyTheJobRegionAndWindow() throws Exception {
        Instant end = NOW.minus(Duration.ofMinutes(1));
        UUID job = insertJob(SOUTHWEST, 7, end);
        insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(1)));
        insertReport(SOUTHWEST, "UNDER_REVIEW", end.minus(Duration.ofDays(2)));
        insertReport(SOUTHWEST, "DISMISSED", end.minus(Duration.ofDays(3)));
        insertReport(SOUTHWEST, "RESOLVED", end.minus(Duration.ofDays(7)));
        insertReport(SOUTHWEST, "IN_PROGRESS", end.minus(Duration.ofDays(10)));
        insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(20)));
        insertReport(SOUTHWEST, "REGISTERED", end.plus(Duration.ofSeconds(30)));
        insertReport(NORTHWEST, "REGISTERED", end.minus(Duration.ofDays(1)));

        String lease = leaseOf(claim().andExpect(status().isOk()));

        String body = tool(job, "indicators", lease).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<String, Object> indicators = indicatorMap(body);
        assertThat(indicators)
                .containsEntry("current.total", 4)
                .containsEntry("current.registered", 1)
                .containsEntry("current.underReview", 1)
                .containsEntry("current.inProgress", 0)
                .containsEntry("current.resolved", 1)
                .containsEntry("current.dismissed", 1)
                .containsEntry("previous.total", 1)
                .containsEntry("change.absolute", 3)
                .containsEntry("change.percent", 300.0)
                .containsEntry("current.pendingShare", 0.5)
                .containsEntry("current.dismissedShare", 0.5)
                .containsEntry("open.now", 4)
                .containsEntry("open.oldestDays", 20);

        mockMvc.perform(MockMvcRequestBuilders.get("/api/analyses/" + job)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.indicators[0].id").value("current.total"))
                .andExpect(jsonPath("$.indicators[0].value").value(4));
    }

    @Test
    void scn_rf09_10_snapshotAndToolsCarryNoPersonalData() throws Exception {
        Instant end = NOW.minus(Duration.ofMinutes(1));
        UUID job = insertJob(SOUTHWEST, 7, end);
        UUID report = insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(1)));
        String photoKey = jdbcTemplate.queryForObject("SELECT photo_key FROM reports WHERE id = ?", String.class,
                report);

        String lease = leaseOf(claim().andExpect(status().isOk()));

        List<String> outputs = new ArrayList<>();
        outputs.add(jdbcTemplate.queryForObject("SELECT data_snapshot::text FROM ai_analyses WHERE id = ?",
                String.class, job));
        for (String name : List.of("region-summary", "compare-periods", "indicators")) {
            outputs.add(tool(job, name, lease).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        }
        for (String output : outputs) {
            assertThat(output)
                    .doesNotContain("Pimpolho").doesNotContain("Piscina")
                    .doesNotContain("Hermengarda").doesNotContain("hermengarda.claim@exemplo.dev")
                    .doesNotContain(authorId.toString()).doesNotContain(agentId.toString())
                    .doesNotContain(report.toString()).doesNotContain(photoKey)
                    .doesNotContain("-22.7391").doesNotContain("-47.3312")
                    .doesNotContain("latitude").doesNotContain("description");
        }
    }

    @Test
    void scn_rf09_11_toolsReturnSlicesOfTheFrozenSnapshot() throws Exception {
        Instant end = NOW.minus(Duration.ofMinutes(1));
        UUID job = insertJob(SOUTHWEST, 7, end);
        UUID report = insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(1)));
        insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(9)));
        String lease = leaseOf(claim().andExpect(status().isOk()));

        String summary = tool(job, "region-summary", lease).andExpect(status().isOk())
                .andExpect(jsonPath("$.region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.window.days").value(7))
                .andExpect(jsonPath("$.window.end").value("2026-12-04T12:59:00Z"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(indicatorMap(summary).keySet()).containsExactly("current.total", "current.registered",
                "current.underReview", "current.inProgress", "current.resolved", "current.dismissed", "open.now",
                "open.oldestDays");

        String compare = tool(job, "compare-periods", lease).andExpect(status().isOk())
                .andExpect(jsonPath("$.window.previousStart").value("2026-11-20T12:59:00Z"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(indicatorMap(compare)).containsExactly(Map.entry("current.total", 1),
                Map.entry("previous.total", 1), Map.entry("change.absolute", 0), Map.entry("change.percent", 0.0));

        String before = tool(job, "indicators", lease).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        jdbcTemplate.update("UPDATE reports SET status = 'DISMISSED' WHERE id = ?", report);
        insertReport(SOUTHWEST, "REGISTERED", end.minus(Duration.ofDays(2)));
        String after = tool(job, "indicators", lease).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(after).isEqualTo(before);
    }

    @Test
    void scn_rf09_15_toolsRequireTheCurrentLease() throws Exception {
        UUID job = insertJob(SOUTHWEST, 7, NOW.minus(Duration.ofMinutes(1)));
        String lease = leaseOf(claim().andExpect(status().isOk()));

        for (String name : List.of("region-summary", "compare-periods", "indicators")) {
            tool(job, name, UUID.randomUUID().toString())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ANALYSIS_LEASE_CONFLICT"));
            tool(job, name, null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ANALYSIS_LEASE_CONFLICT"));
            tool(UUID.randomUUID(), name, lease)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_FOUND"));
        }

        clock.advance(Duration.ofMinutes(5));
        tool(job, "indicators", lease)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_LEASE_CONFLICT"));
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private UUID insertJob(UUID region, int days, Instant requestedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_analyses (id, region_id, requested_by, window_days, window_start, window_end, status,
                                         attempts, requested_at)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 0, ?)
                """, id, region, agentId, days, Timestamp.from(requestedAt.minus(Duration.ofDays(days))),
                Timestamp.from(requestedAt), Timestamp.from(requestedAt));
        return id;
    }

    private UUID insertReport(UUID region, String status, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, -22.7391, -47.3312, ?, ?, ?, ?, 0)
                """, id, UUID.randomUUID(), authorId, region, DESCRIPTION, status, UUID.randomUUID() + ".jpg",
                Timestamp.from(createdAt), Timestamp.from(createdAt));
        return id;
    }

    private ResultActions claim() throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                .header(WORKER_KEY_HEADER, workerKey));
    }

    private ResultActions tool(UUID job, String name, String lease) throws Exception {
        var request = MockMvcRequestBuilders.get("/api/internal/analyses/" + job + "/tools/" + name)
                .header(WORKER_KEY_HEADER, workerKey);
        if (lease != null) {
            request.header(LEASE_HEADER, lease);
        }
        return mockMvc.perform(request);
    }

    private static String leaseOf(ResultActions result) throws Exception {
        MvcResult mvc = result.andReturn();
        return JsonPath.read(mvc.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.leaseToken");
    }

    /** Indicadores da resposta de uma ferramenta, por {@code id}, na ordem em que vieram. */
    private static Map<String, Object> indicatorMap(String body) {
        List<Map<String, Object>> items = JsonPath.read(body, "$.indicators");
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        items.forEach(item -> map.put((String) item.get("id"), item.get("value")));
        return map;
    }
}
