package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Lista de trabalho do agente: das mais antigas para as mais novas, com filtro por status (T1.08, RF07).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AgentReportListIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String REGION_ID = "00000000-0000-0000-0000-000000000001";
    private static final Instant BASE = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    private ApiTestClient api;
    private String agent;
    private UUID citizenA;
    private UUID citizenB;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        agent = userWithRole("lista.agente.x@exemplo.dev", "AGENT");
        userWithRole("lista.agente.a@exemplo.dev", "CITIZEN");
        userWithRole("lista.agente.b@exemplo.dev", "CITIZEN");
        citizenA = userId("lista.agente.a@exemplo.dev");
        citizenB = userId("lista.agente.b@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf07_7_agentListsAllReportsOldestFirstIncludingFinalOnes() throws Exception {
        UUID newest = insertReport(citizenA, "RESOLVED", BASE.plus(Duration.ofDays(2)));
        UUID oldest = insertReport(citizenB, "REGISTERED", BASE);
        UUID middle = insertReport(citizenA, "DISMISSED", BASE.plus(Duration.ofDays(1)));

        list("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(oldest.toString()))
                .andExpect(jsonPath("$.items[1].id").value(middle.toString()))
                .andExpect(jsonPath("$.items[2].id").value(newest.toString()))
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[0].region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.items[0].photoUrl").value("/api/reports/" + oldest + "/photo"))
                .andExpect(jsonPath("$.items[0].publicId").doesNotExist())
                .andExpect(jsonPath("$.items[0].authorId").doesNotExist())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void scn_rf07_7_filterByStatusAndPaginateStably() throws Exception {
        List<UUID> registered = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            // Grupos de 4 com a mesma data: a ordem entre empatados precisa ser estável (id crescente).
            registered.add(insertReport(i % 2 == 0 ? citizenA : citizenB, "REGISTERED",
                    BASE.plus(Duration.ofHours(i / 4))));
        }
        insertReport(citizenA, "UNDER_REVIEW", BASE);
        insertReport(citizenA, "RESOLVED", BASE);

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            String body = list("?status=REGISTERED&page=" + page + "&size=5")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(12))
                    .andExpect(jsonPath("$.totalPages").value(3))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            List<String> statuses = JsonPath.read(body, "$.items[*].status");
            assertThat(statuses).containsOnly("REGISTERED");
            seen.addAll(JsonPath.read(body, "$.items[*].id"));
        }
        List<String> expected = registered.stream()
                .sorted(Comparator.comparing((UUID id) -> createdAt(id)).thenComparing(UUID::toString))
                .map(UUID::toString).toList();
        assertThat(seen).containsExactlyElementsOf(expected);

        list("?status=UNDER_REVIEW")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].status").value("UNDER_REVIEW"));
        list("?status=IN_PROGRESS")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void scn_rf07_7_invalidFilterAndPaginationReturnFieldErrors() throws Exception {
        list("?status=FOO&size=51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.status")
                        .value("deve ser um dos status: REGISTERED, UNDER_REVIEW, IN_PROGRESS, RESOLVED, DISMISSED"))
                .andExpect(jsonPath("$.fields.size").value("deve ser um número inteiro entre 1 e 50"));
        list("?status=registered")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.status").isNotEmpty());
    }

    @Test
    void scn_rnf04_1_onlyAgentsUseTheList() throws Exception {
        String citizen = api.token("lista.agente.a@exemplo.dev", PASSWORD);
        String admin = userWithRole("lista.agente.admin@exemplo.dev", "ADMIN");

        for (String token : List.of(citizen, admin)) {
            perform("", token)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        perform("", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private Instant createdAt(UUID id) {
        return jdbcTemplate.queryForObject("SELECT created_at FROM reports WHERE id = ?", Timestamp.class, id)
                .toInstant();
    }

    private UUID insertReport(UUID author, String status, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?::uuid, 'Pneus com água parada no quintal.', -22.739, -47.331, ?, ?, ?, ?, 0)
                """, id, UUID.randomUUID(), author, REGION_ID, status, UUID.randomUUID() + ".jpg",
                Timestamp.from(createdAt), Timestamp.from(createdAt));
        return id;
    }

    private ResultActions list(String query) throws Exception {
        return perform(query, agent);
    }

    private ResultActions perform(String query, String token) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get("/api/agent/reports" + query);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }
}
