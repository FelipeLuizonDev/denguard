package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.report.domain.Report;
import com.denguard.report.repository.ReportRepository;
import com.denguard.report.repository.StatusHistoryRepository;
import com.denguard.support.ApiTestClient;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Atendimento: corrida entre dois agentes, atomicidade da mudança com o histórico e logs sem a observação
 * (T1.08).
 */
@SpringBootTest
// Sem o dump do MockMvc em falhas: ele traria e-mail e senha do setUp para a captura de saída do SCN-RF07-10.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ReportHandlingSafetyIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String REGION_ID = "00000000-0000-0000-0000-000000000001";
    private static final String NOTE = "Falei com a Dona Maria, moradora da Rua das Flores 123.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    /**
     * Proxy compartilhado: dentro de uma resposta simulada, opera na transação da requisição em curso. Usado no
     * lugar de {@code callRealMethod()}, que não funciona no spy de um repositório (interface).
     */
    @PersistenceContext
    private EntityManager entityManager;

    @MockitoSpyBean
    private StatusHistoryRepository historyRepository;

    @MockitoSpyBean
    private ReportRepository reportRepository;

    private ApiTestClient api;
    private String agentX;
    private String agentY;
    private UUID idX;
    private UUID citizen;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        agentX = userWithRole("seguranca.x@exemplo.dev", "AGENT");
        agentY = userWithRole("seguranca.y@exemplo.dev", "AGENT");
        userWithRole("seguranca.cidadao@exemplo.dev", "CITIZEN");
        idX = userId("seguranca.x@exemplo.dev");
        citizen = userId("seguranca.cidadao@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf07_6_concurrentChangesWithSameVersionOnlyOneWins() throws Exception {
        UUID report = insertReport();
        // As duas requisições passam pela conferência de version antes de qualquer uma gravar.
        CyclicBarrier bothChecked = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothChecked.await(10, TimeUnit.SECONDS);
            entityManager.persist(invocation.getArgument(0));
            return invocation.getArgument(0);
        }).when(historyRepository).save(any());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> fromX = pool.submit(() -> changeStatus(agentX, report, "UNDER_REVIEW"));
            Future<Integer> fromY = pool.submit(() -> changeStatus(agentY, report, "UNDER_REVIEW"));
            List<Integer> statuses = List.of(fromX.get(30, TimeUnit.SECONDS), fromY.get(30, TimeUnit.SECONDS));

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbcTemplate.queryForObject("SELECT version FROM reports WHERE id = ?", Long.class, report))
                .isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM status_history", Long.class)).isEqualTo(1L);
    }

    @Test
    void scn_rf07_6_losingRequestGetsVersionConflictCode() throws Exception {
        UUID report = insertReport();
        CyclicBarrier bothChecked = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothChecked.await(10, TimeUnit.SECONDS);
            entityManager.persist(invocation.getArgument(0));
            return invocation.getArgument(0);
        }).when(historyRepository).save(any());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> fromX = pool.submit(() -> changeStatusBody(agentX, report));
            Future<String> fromY = pool.submit(() -> changeStatusBody(agentY, report));
            List<String> bodies = List.of(fromX.get(30, TimeUnit.SECONDS), fromY.get(30, TimeUnit.SECONDS));

            assertThat(bodies).filteredOn(body -> body.contains("\"code\"")).singleElement()
                    .asString().contains("\"code\":\"VERSION_CONFLICT\"").contains("\"status\":409");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void scn_rf15_2_failureWhileSavingHistoryRollsBackStatusChange() throws Exception {
        UUID report = insertReport();
        doThrow(new IllegalStateException("falha simulada no histórico")).when(historyRepository).save(any());

        patch(agentX, report, "UNDER_REVIEW")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertUnchanged(report);
    }

    @Test
    void scn_rf15_2_failureAfterFlushRollsBackStatusAndHistory() throws Exception {
        UUID report = insertReport();
        // A mudança e o histórico já foram enviados ao banco quando a falha acontece.
        doAnswer(invocation -> {
            entityManager.flush();
            assertThat(jdbcTemplateInTransactionSeesChange(invocation.getArgument(0))).isTrue();
            throw new IllegalStateException("falha simulada depois do flush");
        }).when(reportRepository).saveAndFlush(any(Report.class));

        patch(agentX, report, "UNDER_REVIEW")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertUnchanged(report);
    }

    @Test
    void scn_rf07_10_logsHaveIdsAndStatusesButNotTheNote(CapturedOutput output) throws Exception {
        UUID report = insertReport();
        int before = output.getAll().length();

        patch(agentX, report, "UNDER_REVIEW").andExpect(status().isOk());
        patch(agentX, report, "RESOLVED").andExpect(status().isConflict());

        String logs = output.getAll().substring(before);
        assertThat(logs.lines().filter(line -> line.contains(report.toString()) && line.contains(idX.toString())
                && line.contains("REGISTERED") && line.contains("UNDER_REVIEW"))).hasSize(1);
        assertThat(logs).doesNotContain("Dona Maria").doesNotContain("Rua das Flores")
                .doesNotContain("seguranca.x@exemplo.dev");
    }

    /** Confirma, na própria transação, que a mudança e o histórico chegaram ao banco antes da falha. */
    private boolean jdbcTemplateInTransactionSeesChange(Report report) {
        Object status = entityManager.createNativeQuery("SELECT status FROM reports WHERE id = :id")
                .setParameter("id", report.getId()).getSingleResult();
        Number history = (Number) entityManager.createNativeQuery(
                "SELECT count(*) FROM status_history WHERE report_id = :id")
                .setParameter("id", report.getId()).getSingleResult();
        return "UNDER_REVIEW".equals(status) && history.intValue() == 1;
    }

    private void assertUnchanged(UUID report) {
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT status, version FROM reports WHERE id = ?", report);
        assertThat(row.get("status")).isEqualTo("REGISTERED");
        assertThat(row.get("version")).isEqualTo(0L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM status_history", Long.class)).isZero();
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private UUID insertReport() {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?::uuid, 'Pneus com água parada no quintal.', -22.739, -47.331, 'REGISTERED',
                        ?, ?, ?, 0)
                """, id, UUID.randomUUID(), citizen, REGION_ID, UUID.randomUUID() + ".jpg", now, now);
        return id;
    }

    private int changeStatus(String token, UUID report, String target) throws Exception {
        return patch(token, report, target).andReturn().getResponse().getStatus();
    }

    private String changeStatusBody(String token, UUID report) throws Exception {
        return patch(token, report, "UNDER_REVIEW").andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private org.springframework.test.web.servlet.ResultActions patch(String token, UUID report, String target)
            throws Exception {
        String json = "{\"status\":\"" + target + "\",\"note\":\"" + NOTE + "\",\"version\":0}";
        return mockMvc.perform(MockMvcRequestBuilders.patch("/api/reports/" + report + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)));
    }
}
