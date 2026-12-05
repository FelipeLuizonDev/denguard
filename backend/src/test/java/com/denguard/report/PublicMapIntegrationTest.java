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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Mapa público (T1.09, RF04, RNF10): sem login, só denúncias não finalizadas, coordenadas aproximadas e nenhum
 * dado que leve ao autor. As denúncias entram direto no banco, com status, datas e coordenadas controlados.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PublicMapIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String REGION_ID = "00000000-0000-0000-0000-000000000001";
    private static final Instant BASE = Instant.parse("2026-11-01T10:00:00Z");
    private static final String DESCRIPTION = "Caixa d'água destampada atrás da padaria Zebrinha.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    private UUID authorA;
    private UUID authorB;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        api.register("Gertrudes Quixabeira", "gertrudes.mapa@exemplo.dev", PASSWORD);
        api.register("Pessoa Teste", "mapa.b@exemplo.dev", PASSWORD);
        authorA = userId("gertrudes.mapa@exemplo.dev");
        authorB = userId("mapa.b@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf04_1_anonymousSeesPointsOfAllAuthors() throws Exception {
        Report fromA = insertReport(authorA, "REGISTERED", BASE, -22.7394917, -47.3317777);
        Report fromB = insertReport(authorB, "UNDER_REVIEW", BASE.plus(Duration.ofDays(1)), -22.7395, -47.3314);

        map("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].publicId").value(fromB.publicId().toString()))
                .andExpect(jsonPath("$.items[0].status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.items[0].latitude").value(-22.740))
                .andExpect(jsonPath("$.items[0].longitude").value(-47.331))
                .andExpect(jsonPath("$.items[0].region.id").value(REGION_ID))
                .andExpect(jsonPath("$.items[0].region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.items[1].publicId").value(fromA.publicId().toString()))
                .andExpect(jsonPath("$.items[1].status").value("REGISTERED"))
                .andExpect(jsonPath("$.items[1].latitude").value(-22.739))
                .andExpect(jsonPath("$.items[1].longitude").value(-47.332))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void scn_rf04_2_onlyOpenReportsAppear() throws Exception {
        List<String> open = new ArrayList<>();
        int day = 0;
        for (String status : List.of("REGISTERED", "UNDER_REVIEW", "IN_PROGRESS", "RESOLVED", "DISMISSED")) {
            Report report = insertReport(authorA, status, BASE.plus(Duration.ofDays(day++)), -22.739, -47.331);
            if (!status.equals("RESOLVED") && !status.equals("DISMISSED")) {
                open.add(report.publicId().toString());
            }
        }

        String body = map("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        List<String> ids = JsonPath.read(body, "$.items[*].publicId");
        List<String> statuses = JsonPath.read(body, "$.items[*].status");
        assertThat(ids).containsExactlyInAnyOrderElementsOf(open);
        assertThat(statuses).containsExactlyInAnyOrder("REGISTERED", "UNDER_REVIEW", "IN_PROGRESS");
    }

    @Test
    void scn_rf04_3_invalidPaginationReturnsFieldErrorsTogether() throws Exception {
        for (Map.Entry<String, String> invalid : Map.of(
                "?size=0", "size", "?size=101", "size", "?size=abc", "size",
                "?page=-1", "page", "?page=x", "page").entrySet()) {
            map(invalid.getKey())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fields." + invalid.getValue()).isNotEmpty());
        }
        map("?page=-1&size=101")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.page").value("deve ser um número inteiro maior ou igual a 0"))
                .andExpect(jsonPath("$.fields.size").value("deve ser um número inteiro entre 1 e 100"));
        map("?size=100").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));
        map("?size=1").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(1));
        map("").andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void scn_rf04_5_pagesAreStableWithTiedDates() throws Exception {
        List<Report> reports = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            reports.add(insertReport(authorA, "REGISTERED", BASE, -22.739, -47.331));
        }
        // Mesma data: a ordem vem do id, do maior para o menor. O PostgreSQL compara UUID byte a byte, o que
        // equivale ao texto hexadecimal (UUID.compareTo do Java compara com sinal e daria outra ordem).
        List<String> expected = reports.stream()
                .sorted((a, b) -> b.id().toString().compareTo(a.id().toString()))
                .map(report -> report.publicId().toString())
                .toList();

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 2; page++) {
            String body = map("?page=" + page + "&size=2")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(3))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            seen.addAll(JsonPath.read(body, "$.items[*].publicId"));
        }

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void scn_rf04_7_emptyMapReturnsEmptyPage() throws Exception {
        insertReport(authorA, "RESOLVED", BASE, -22.739, -47.331);

        map("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void scn_rnf10_1_rawJsonHasNoPersonalOrExactData() throws Exception {
        Report report = insertReport(authorA, "IN_PROGRESS", BASE, -22.7394917, -47.3317777);
        String photoKey = jdbcTemplate.queryForObject("SELECT photo_key FROM reports WHERE id = ?", String.class,
                report.id());

        String body = map("").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body)
                .doesNotContain("Gertrudes").doesNotContain("Quixabeira")
                .doesNotContain("gertrudes.mapa@exemplo.dev")
                .doesNotContain("Zebrinha")
                .doesNotContain(authorA.toString())
                .doesNotContain(report.id().toString())
                .doesNotContain(photoKey)
                .doesNotContain("photo")
                .doesNotContain("22.7394917").doesNotContain("47.3317777")
                .doesNotContain("2026-11-01")
                .doesNotContain("createdAt").doesNotContain("updatedAt").doesNotContain("version");
        Map<String, Object> item = JsonPath.read(body, "$.items[0]");
        assertThat(item).containsOnlyKeys("publicId", "region", "latitude", "longitude", "status");
        Map<String, Object> region = JsonPath.read(body, "$.items[0].region");
        assertThat(region).containsOnlyKeys("id", "name");
    }

    private record Report(UUID id, UUID publicId) {
    }

    private UUID userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
    }

    private Report insertReport(UUID author, String status, Instant createdAt, double latitude, double longitude) {
        UUID id = UUID.randomUUID();
        UUID publicId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?, ?::uuid, ?, ?, ?, ?, ?, ?, ?, 0)
                """, id, publicId, author, REGION_ID, DESCRIPTION, latitude, longitude, status,
                UUID.randomUUID() + ".jpg", Timestamp.from(createdAt), Timestamp.from(createdAt));
        return new Report(id, publicId);
    }

    private ResultActions map(String query) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/public/map" + query));
    }
}
