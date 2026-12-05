package com.denguard.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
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

/**
 * Autorização por papel, sempre lido do banco (RNF04, T1.03).
 * Agente e administrador são cidadãos cadastrados pela API e promovidos direto no banco pelo teste.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class RoleAuthorizationIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String AGENT_PROBE = "/api/agent/test/probe";
    private static final String ADMIN_PROBE = "/api/admin/test/probe";
    private static final String INTERNAL_PROBE = "/api/internal/test/probe";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private MutableClock clock;

    private ApiTestClient api;
    private String citizenToken;
    private String agentToken;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(MutableClockConfiguration.START);
        jdbcTemplate.update("DELETE FROM users");
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        citizenToken = userWithRole("cidadao.papel@exemplo.dev", "CITIZEN");
        agentToken = userWithRole("agente.papel@exemplo.dev", "AGENT");
        adminToken = userWithRole("admin.papel@exemplo.dev", "ADMIN");
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private ResultActions call(String path, String token) throws Exception {
        var request = get(path);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private void expectForbidden(String path, String token) throws Exception {
        call(path, token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    private void expectUnauthenticated(String path) throws Exception {
        call(path, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void scn_rnf04_6_agentPrefixIsOnlyForAgents() throws Exception {
        expectForbidden(AGENT_PROBE, citizenToken);
        expectForbidden(AGENT_PROBE, adminToken);
        call(AGENT_PROBE, agentToken).andExpect(status().isOk()).andExpect(content().string("AGENT"));
        expectUnauthenticated(AGENT_PROBE);
    }

    @Test
    void scn_rnf04_7_adminPrefixIsOnlyForAdmins() throws Exception {
        expectForbidden(ADMIN_PROBE, citizenToken);
        expectForbidden(ADMIN_PROBE, agentToken);
        call(ADMIN_PROBE, adminToken).andExpect(status().isOk()).andExpect(content().string("ADMIN"));
        expectUnauthenticated(ADMIN_PROBE);
    }

    @Test
    void scn_rnf04_8_internalPrefixIsClosedToEveryUser() throws Exception {
        // Desde a T1.10 (ADR 0006) só a chave do worker autentica ali: token de usuário nem é lido, então é 401.
        for (String token : new String[] {citizenToken, agentToken, adminToken}) {
            call(INTERNAL_PROBE, token)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        expectUnauthenticated(INTERNAL_PROBE);
    }

    @Test
    void scn_rnf04_9_roleChangeInDatabaseAppliesToExistingToken() throws Exception {
        expectForbidden(AGENT_PROBE, citizenToken);

        jdbcTemplate.update("UPDATE users SET role = 'AGENT' WHERE email = 'cidadao.papel@exemplo.dev'");
        call(AGENT_PROBE, citizenToken).andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET role = 'CITIZEN' WHERE email = 'cidadao.papel@exemplo.dev'");
        expectForbidden(AGENT_PROBE, citizenToken);
    }

    @Test
    void scn_rnf04_10_methodRuleOutsidePrefixes() throws Exception {
        call("/api/test/citizen-only", citizenToken)
                .andExpect(status().isOk())
                .andExpect(content().string("CITIZEN"));
        expectForbidden("/api/test/citizen-only", agentToken);
        expectForbidden("/api/test/citizen-only", adminToken);
    }
}
