package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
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
 * Lista paginada das próprias denúncias (T1.07, RF08). As denúncias entram direto no banco, com datas
 * controladas, para testar ordem e paginação sem enviar dezenas de fotos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class MyReportsIntegrationTest {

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
    private String tokenA;
    private String tokenB;
    private UUID idA;
    private UUID idB;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        tokenA = userWithRole("lista.a@exemplo.dev", "CITIZEN");
        tokenB = userWithRole("lista.b@exemplo.dev", "CITIZEN");
        idA = userId("lista.a@exemplo.dev");
        idB = userId("lista.b@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf08_1_citizenListsOnlyOwnReportsNewestFirst() throws Exception {
        UUID oldest = insertReport(idA, BASE);
        UUID newest = insertReport(idA, BASE.plus(Duration.ofDays(2)));
        UUID middle = insertReport(idA, BASE.plus(Duration.ofDays(1)));
        insertReport(idB, BASE.plus(Duration.ofDays(3)));

        mine(tokenA, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(newest.toString()))
                .andExpect(jsonPath("$.items[1].id").value(middle.toString()))
                .andExpect(jsonPath("$.items[2].id").value(oldest.toString()))
                .andExpect(jsonPath("$.items[0].status").value("REGISTERED"))
                .andExpect(jsonPath("$.items[0].region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.items[0].description").value("Pneus com água parada no quintal."))
                .andExpect(jsonPath("$.items[0].photoUrl").value("/api/reports/" + newest + "/photo"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-11-03T10:00:00Z"))
                .andExpect(jsonPath("$.items[0].updatedAt").value("2026-11-03T10:00:00Z"))
                .andExpect(jsonPath("$.items[0].publicId").doesNotExist())
                .andExpect(jsonPath("$.items[0].photoKey").doesNotExist())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1));

        mine(tokenB, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void scn_rf08_1_authorFilterCannotBeOverriddenByParameter() throws Exception {
        insertReport(idB, BASE);

        mine(tokenA, "?userId=" + idB + "&authorId=" + idB)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void scn_rf08_4_pagesAreStableWithoutRepetitionEvenWithTies() throws Exception {
        List<UUID> expected = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            // Grupos de 5 com a mesma data: a ordem entre empatados precisa ser estável.
            expected.add(insertReport(idA, BASE.plus(Duration.ofHours(i / 5))));
        }

        List<String> seen = new ArrayList<>();
        int[] sizes = {10, 10, 5};
        for (int page = 0; page < 3; page++) {
            String body = mine(tokenA, "?page=" + page + "&size=10")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page").value(page))
                    .andExpect(jsonPath("$.size").value(10))
                    .andExpect(jsonPath("$.totalItems").value(25))
                    .andExpect(jsonPath("$.totalPages").value(3))
                    .andExpect(jsonPath("$.items.length()").value(sizes[page]))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            seen.addAll(JsonPath.read(body, "$.items[*].id"));
        }

        assertThat(seen).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(expected.stream().map(UUID::toString).toList());
        List<String> createdAt = new ArrayList<>();
        for (String id : seen) {
            createdAt.add(jdbcTemplate.queryForObject("SELECT created_at FROM reports WHERE id = ?::uuid",
                    Timestamp.class, id).toInstant().toString());
        }
        assertThat(createdAt).isSortedAccordingTo((a, b) -> b.compareTo(a));

        mine(tokenA, "?page=5&size=10")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(25))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void scn_rf08_4_invalidPaginationReturnsFieldErrors() throws Exception {
        for (Map.Entry<String, String> invalid : Map.of(
                "?size=0", "size", "?size=51", "size", "?size=abc", "size",
                "?page=-1", "page", "?page=x", "page").entrySet()) {
            mine(tokenA, invalid.getKey())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fields." + invalid.getValue()).isNotEmpty());
        }
        mine(tokenA, "?page=-1&size=51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.page").value("deve ser um número inteiro maior ou igual a 0"))
                .andExpect(jsonPath("$.fields.size").value("deve ser um número inteiro entre 1 e 50"));
        mine(tokenA, "?size=1").andExpect(status().isOk());
        mine(tokenA, "?size=50").andExpect(status().isOk());
    }

    @Test
    void scn_rf08_5_citizenWithoutReportsGetsEmptyPage() throws Exception {
        mine(tokenA, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void scn_rnf04_17_onlyCitizensUseMine() throws Exception {
        String agent = userWithRole("lista.agente@exemplo.dev", "AGENT");
        String admin = userWithRole("lista.admin@exemplo.dev", "ADMIN");

        for (String token : List.of(agent, admin)) {
            mine(token, "")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        mine(null, "")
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

    private UUID insertReport(UUID author, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?::uuid, 'Pneus com água parada no quintal.', -22.739, -47.331, 'REGISTERED',
                        ?, ?, ?, 0)
                """, id, UUID.randomUUID(), author, REGION_ID, UUID.randomUUID() + ".jpg",
                Timestamp.from(createdAt), Timestamp.from(createdAt));
        return id;
    }

    private ResultActions mine(String token, String query) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get("/api/reports/mine" + query);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }
}
