package com.denguard.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
 * Pedido e consulta de análise pelo agente (T1.10, RF09): 202 com o job, janela pelo relógio, validação, perfis
 * e pedido repetido.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class AnalysisRequestIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String SOUTHWEST = "00000000-0000-0000-0000-000000000001";
    private static final String NORTHWEST = "00000000-0000-0000-0000-000000000002";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private MutableClock clock;

    private ApiTestClient api;
    private String agent;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        clock.set(MutableClockConfiguration.START);
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        agent = userWithRole("analise.agente@exemplo.dev", "AGENT");
    }

    /** Outros testes apagam usuários; análises que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM ai_analyses");
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf09_1_agentRequestsAnalysisAndGetsPendingJob() throws Exception {
        String body = request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attempts").value(0))
                .andExpect(jsonPath("$.region.id").value(SOUTHWEST))
                .andExpect(jsonPath("$.region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.windowDays").value(7))
                .andExpect(jsonPath("$.windowStart").value("2026-11-27T13:00:00Z"))
                .andExpect(jsonPath("$.windowEnd").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.requestedAt").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.completedAt").isEmpty())
                .andExpect(jsonPath("$.indicators").isEmpty())
                .andExpect(jsonPath("$.result").isEmpty())
                .andExpect(jsonPath("$.failure").isEmpty())
                .andExpect(jsonPath("$.leaseToken").doesNotExist())
                .andExpect(jsonPath("$.requestedBy").doesNotExist())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM ai_analyses WHERE id = ?::uuid", String.class, id))
                .isEqualTo("PENDING");
        get(agent, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void scn_rf09_1_locationHeaderPointsToTheJob() throws Exception {
        ResultActions result = request(agent, "{\"regionId\":\"" + SOUTHWEST + "\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.windowDays").value(30));
        String id = JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");

        result.andExpect(header().string(HttpHeaders.LOCATION, "/api/analyses/" + id));
    }

    @Test
    void scn_rf09_2_invalidFieldsAreReportedTogether() throws Exception {
        request(agent, "{\"regionId\":\"" + UUID.randomUUID() + "\",\"windowDays\":10}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.regionId").value("região não encontrada"))
                .andExpect(jsonPath("$.fields.windowDays").value("deve ser 7, 14 ou 30"));
        request(agent, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.regionId").value("é obrigatório"));
        request(agent, "{\"regionId\":\"nao-e-uuid\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.regionId").isNotEmpty());
        request(agent, "{\"regionId\":")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_analyses", Long.class)).isZero();
    }

    @Test
    void scn_rf09_3_onlyAgentsRequestAndReadAnalyses() throws Exception {
        String id = JsonPath.read(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\"}")
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        String citizen = userWithRole("analise.cidadao@exemplo.dev", "CITIZEN");
        String admin = userWithRole("analise.admin@exemplo.dev", "ADMIN");

        for (String token : List.of(citizen, admin)) {
            request(token, "{\"regionId\":\"" + NORTHWEST + "\"}")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            get(token, id).andExpect(status().isForbidden());
        }
        request(null, "{\"regionId\":\"" + NORTHWEST + "\"}").andExpect(status().isUnauthorized());
        get(null, id).andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_analyses", Long.class)).isEqualTo(1L);
    }

    @Test
    void scn_rf09_4_sameRequestWhileInProgressReturnsTheSameJob() throws Exception {
        String first = idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}")
                .andExpect(status().isAccepted()));
        String again = idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}")
                .andExpect(status().isAccepted()));
        String otherWindow = idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":14}"));
        String otherRegion = idOf(request(agent, "{\"regionId\":\"" + NORTHWEST + "\",\"windowDays\":7}"));

        assertThat(again).isEqualTo(first);
        assertThat(List.of(otherWindow, otherRegion)).doesNotContain(first).doesNotHaveDuplicates();

        jdbcTemplate.update("UPDATE ai_analyses SET status = 'RUNNING', attempts = 1 WHERE id = ?::uuid", first);
        assertThat(idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}"))).isEqualTo(first);

        jdbcTemplate.update("UPDATE ai_analyses SET status = 'FAILED' WHERE id = ?::uuid", first);
        assertThat(idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}")))
                .isNotEqualTo(first);
    }

    @Test
    void scn_rf09_4_simultaneousIdenticalRequestsCreateOneJob() throws Exception {
        CyclicBarrier start = new CyclicBarrier(4);
        Callable<String> call = () -> {
            start.await(10, TimeUnit.SECONDS);
            return idOf(request(agent, "{\"regionId\":\"" + SOUTHWEST + "\",\"windowDays\":7}")
                    .andExpect(status().isAccepted()));
        };
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<String>> futures = pool.invokeAll(List.of(call, call, call, call));
            List<String> ids = futures.stream().map(future -> {
                try {
                    return future.get(30, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();

            assertThat(ids).containsOnly(ids.get(0));
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_analyses", Long.class)).isEqualTo(1L);
    }

    @Test
    void scn_rf09_5_unknownOrMalformedIdIsRejected() throws Exception {
        get(agent, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Análise não encontrada."));
        get(agent, "nao-e-uuid")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
    }

    private ResultActions request(String token, String json) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post("/api/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8));
        return perform(request, token);
    }

    private ResultActions get(String token, String id) throws Exception {
        return perform(MockMvcRequestBuilders.get("/api/analyses/" + id), token);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }
}
