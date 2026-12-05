package com.denguard.analysis;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Credencial própria do worker (T1.10, ADR 0006): só a chave abre {@code /api/internal/**}, e ela não abre nenhuma
 * rota de usuário.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class WorkerCredentialIntegrationTest {

    static final String WORKER_KEY_HEADER = "X-Worker-Key";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Value("${denguard.analysis.worker-key}")
    private String workerKey;

    private String agentToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        api.register("Pessoa Teste", "worker.agente@exemplo.dev", "senha-forte-123");
        jdbcTemplate.update("UPDATE users SET role = 'AGENT' WHERE email = 'worker.agente@exemplo.dev'");
        agentToken = api.token("worker.agente@exemplo.dev", "senha-forte-123");
    }

    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM ai_analyses");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf09_6_internalRoutesRejectMissingOrWrongKeyAndUserTokens() throws Exception {
        String id = UUID.randomUUID().toString();
        List<MockHttpServletRequestBuilder> routes = List.of(
                MockMvcRequestBuilders.post("/api/internal/analyses/claim"),
                MockMvcRequestBuilders.get("/api/internal/analyses/" + id + "/tools/region-summary"),
                MockMvcRequestBuilders.get("/api/internal/analyses/" + id + "/tools/compare-periods"),
                MockMvcRequestBuilders.get("/api/internal/analyses/" + id + "/tools/indicators"),
                json(MockMvcRequestBuilders.post("/api/internal/analyses/" + id + "/result")),
                json(MockMvcRequestBuilders.post("/api/internal/analyses/" + id + "/failure")),
                MockMvcRequestBuilders.get("/api/internal/qualquer-coisa"));

        for (MockHttpServletRequestBuilder route : routes) {
            mockMvc.perform(route)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mockMvc.perform(route.header(WORKER_KEY_HEADER, workerKey + "x"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                        .header(WORKER_KEY_HEADER, workerKey.substring(0, workerKey.length() - 1)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void scn_rf09_6_validKeyOpensInternalRoutes() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                        .header(WORKER_KEY_HEADER, workerKey))
                .andExpect(status().isNoContent());
    }

    @Test
    void scn_rf09_6_workerKeyDoesNotOpenUserRoutes() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/analyses/" + UUID.randomUUID())
                        .header(WORKER_KEY_HEADER, workerKey))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(json(MockMvcRequestBuilders.post("/api/analyses"))
                        .header(WORKER_KEY_HEADER, workerKey))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get("/api/agent/reports")
                        .header(WORKER_KEY_HEADER, workerKey))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get("/api/reports/mine")
                        .header(WORKER_KEY_HEADER, workerKey))
                .andExpect(status().isUnauthorized());
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request) {
        return request.contentType(MediaType.APPLICATION_JSON).content("{}".getBytes(StandardCharsets.UTF_8));
    }
}
