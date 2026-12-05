package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Atendimento pelo agente: mudança de status, histórico e visão do agente (T1.08, RF07, RF15, RNF04).
 * As denúncias entram direto no banco, na região de desenvolvimento "Americana Sudoeste".
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class ReportHandlingIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String REGION_ID = "00000000-0000-0000-0000-000000000001";
    private static final String NOTE = "Equipe agendada para vistoria na quinta-feira.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private MutableClock clock;

    private ApiTestClient api;
    private String citizenA;
    private String citizenB;
    private String agentX;
    private String admin;
    private UUID idA;
    private UUID idX;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(MutableClockConfiguration.START);
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        citizenA = userWithRole("atendimento.a@exemplo.dev", "CITIZEN");
        citizenB = userWithRole("atendimento.b@exemplo.dev", "CITIZEN");
        agentX = userWithRole("atendimento.x@exemplo.dev", "AGENT");
        admin = userWithRole("atendimento.admin@exemplo.dev", "ADMIN");
        idA = userId("atendimento.a@exemplo.dev");
        idX = userId("atendimento.x@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf07_1_agentMovesReportToUnderReview() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        clock.advance(Duration.ofMinutes(10));

        changeStatus(agentX, report, "UNDER_REVIEW", "  " + NOTE + "  ", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(report.toString()))
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-04T13:10:00Z"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.photoUrl").value("/api/reports/" + report + "/photo"));

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM reports WHERE id = ?", report);
        assertThat(row.get("status")).isEqualTo("UNDER_REVIEW");
        assertThat(row.get("version")).isEqualTo(1L);
        List<Map<String, Object>> history = jdbcTemplate.queryForList(
                "SELECT * FROM status_history WHERE report_id = ?", report);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("previous_status")).isEqualTo("REGISTERED");
        assertThat(history.get(0).get("new_status")).isEqualTo("UNDER_REVIEW");
        assertThat(history.get(0).get("responsible_id")).isEqualTo(idX);
        assertThat(history.get(0).get("note")).isEqualTo(NOTE);
        assertThat(((Timestamp) history.get(0).get("created_at")).toInstant())
                .isEqualTo(Instant.parse("2026-12-04T13:10:00Z"));
    }

    @Test
    void scn_rf07_2_fullFlowAndDismissals() throws Exception {
        UUID resolved = insertReport(idA, "REGISTERED");
        changeStatus(agentX, resolved, "UNDER_REVIEW", NOTE, 0).andExpect(status().isOk());
        changeStatus(agentX, resolved, "IN_PROGRESS", NOTE, 1).andExpect(status().isOk());
        changeStatus(agentX, resolved, "RESOLVED", NOTE, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.version").value(3));

        UUID fromReview = insertReport(idA, "UNDER_REVIEW");
        changeStatus(agentX, fromReview, "DISMISSED", NOTE, 0).andExpect(status().isOk());
        UUID fromProgress = insertReport(idA, "IN_PROGRESS");
        changeStatus(agentX, fromProgress, "DISMISSED", NOTE, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"));
    }

    @Test
    void scn_rf07_3_invalidTransitionsReturn409AndChangeNothing() throws Exception {
        Map<String, List<String>> invalid = Map.of(
                "REGISTERED", List.of("RESOLVED", "DISMISSED", "REGISTERED", "IN_PROGRESS"),
                "RESOLVED", List.of("UNDER_REVIEW", "DISMISSED"),
                "DISMISSED", List.of("UNDER_REVIEW", "RESOLVED"));
        for (Map.Entry<String, List<String>> entry : invalid.entrySet()) {
            for (String target : entry.getValue()) {
                UUID report = insertReport(idA, entry.getKey());
                changeStatus(agentX, report, target, NOTE, 0)
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
                assertThat(jdbcTemplate.queryForObject("SELECT status FROM reports WHERE id = ?", String.class,
                        report)).isEqualTo(entry.getKey());
            }
        }
        assertThat(historyCount()).isZero();
    }

    @Test
    void scn_rf07_4_noteValidation() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        for (String note : List.of("   ", "a".repeat(501), "Vistoria\u0007 agendada")) {
            changeStatus(agentX, report, "UNDER_REVIEW", note, 0)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fields.note").isNotEmpty());
        }
        patch(agentX, report, "{\"status\":\"UNDER_REVIEW\",\"version\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.note").value("é obrigatório"));
        assertThat(historyCount()).isZero();

        changeStatus(agentX, report, "UNDER_REVIEW", "🦟".repeat(500), 0).andExpect(status().isOk());
        changeStatus(agentX, report, "IN_PROGRESS", "a", 1).andExpect(status().isOk());
    }

    @Test
    void scn_rf07_5_staleVersionReturns409AndChangesNothing() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        changeStatus(agentX, report, "UNDER_REVIEW", NOTE, 0).andExpect(status().isOk());

        changeStatus(agentX, report, "IN_PROGRESS", NOTE, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        // P3: versão antiga e transição inválida ao mesmo tempo → VERSION_CONFLICT.
        changeStatus(agentX, report, "RESOLVED", NOTE, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM reports WHERE id = ?", String.class, report))
                .isEqualTo("UNDER_REVIEW");
        assertThat(historyCount()).isEqualTo(1);
    }

    @Test
    void scn_rf07_8_bodyErrorsTogetherMalformedJsonAndUnknownReport() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");

        patch(agentX, report, "{\"note\":\"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.status").value("é obrigatório"))
                .andExpect(jsonPath("$.fields.note").value("é obrigatório"))
                .andExpect(jsonPath("$.fields.version").value("é obrigatório"));
        patch(agentX, report, "{\"status\":\"FOO\",\"note\":\"ok\",\"version\":-1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.status").isNotEmpty())
                .andExpect(jsonPath("$.fields.version").isNotEmpty());
        patch(agentX, report, "{\"status\": ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        changeStatus(agentX, UUID.randomUUID(), "UNDER_REVIEW", NOTE, 0)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
        assertThat(historyCount()).isZero();
    }

    @Test
    void scn_rf07_9_agentSeesVersionAndAuthorDoesNot() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        changeStatus(agentX, report, "UNDER_REVIEW", NOTE, 0).andExpect(status().isOk());

        get("/api/reports/" + report, agentX)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.version").value(1));
        get("/api/reports/" + report, citizenA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void scn_rf15_1_historyListsEveryChangeInOrder() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        get("/api/reports/" + report + "/history", agentX)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        clock.advance(Duration.ofMinutes(10));
        changeStatus(agentX, report, "UNDER_REVIEW", "Primeira nota", 0).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(10));
        changeStatus(agentX, report, "IN_PROGRESS", "Segunda nota", 1).andExpect(status().isOk());

        get("/api/reports/" + report + "/history", agentX)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].previousStatus").value("REGISTERED"))
                .andExpect(jsonPath("$[0].newStatus").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$[0].note").value("Primeira nota"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-04T13:10:00Z"))
                .andExpect(jsonPath("$[0].responsibleId").value(idX.toString()))
                .andExpect(jsonPath("$[1].previousStatus").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$[1].newStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[1].note").value("Segunda nota"))
                .andExpect(jsonPath("$[1].createdAt").value("2026-12-04T13:20:00Z"));
        get("/api/reports/" + UUID.randomUUID() + "/history", agentX)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
    }

    @Test
    void scn_rnf04_1_onlyAgentsChangeStatus() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");

        for (String token : List.of(citizenA, citizenB, admin)) {
            changeStatus(token, report, "UNDER_REVIEW", NOTE, 0)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        changeStatus(null, report, "UNDER_REVIEW", NOTE, 0)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(historyCount()).isZero();
    }

    @Test
    void scn_rnf04_2_historyVisibilityByRole() throws Exception {
        UUID report = insertReport(idA, "REGISTERED");
        changeStatus(agentX, report, "UNDER_REVIEW", NOTE, 0).andExpect(status().isOk());

        get("/api/reports/" + report + "/history", citizenA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].note").value(NOTE))
                .andExpect(jsonPath("$[0].responsibleId").doesNotExist());
        get("/api/reports/" + report + "/history", agentX)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].responsibleId").value(idX.toString()));
        for (String token : List.of(citizenB, admin)) {
            get("/api/reports/" + report + "/history", token)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        get("/api/reports/" + report + "/history", null).andExpect(status().isUnauthorized());
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private UUID insertReport(UUID author, String status) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?::uuid, 'Pneus com água parada no quintal.', -22.739, -47.331, ?, ?, ?, ?, 0)
                """, id, UUID.randomUUID(), author, REGION_ID, status, UUID.randomUUID() + ".jpg", now, now);
        return id;
    }

    private long historyCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM status_history", Long.class);
    }

    private ResultActions changeStatus(String token, UUID report, String status, String note, long version)
            throws Exception {
        String json = "{\"status\":\"" + status + "\",\"note\":\"" + note.replace("\u0007", "\\u0007")
                + "\",\"version\":" + version + "}";
        return patch(token, report, json);
    }

    private ResultActions patch(String token, UUID report, String json) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.patch("/api/reports/" + report + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(authorized(request, token));
    }

    private ResultActions get(String path, String token) throws Exception {
        return mockMvc.perform(authorized(MockMvcRequestBuilders.get(path), token));
    }

    private static MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request, String token) {
        return token == null ? request : request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
