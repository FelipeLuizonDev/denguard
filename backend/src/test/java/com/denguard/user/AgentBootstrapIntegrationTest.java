package com.denguard.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.user.service.AgentBootstrapService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Conta de agente inicial criada na subida da API a partir da configuração (T1.03).
 * Os testes não apagam usuários: a conta é criada uma vez, na subida deste contexto.
 */
@SpringBootTest(properties = {
        "denguard.bootstrap.agent.email=Agente.Inicial@Exemplo.DEV",
        "denguard.bootstrap.agent.password=senha-do-agente-321"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class AgentBootstrapIntegrationTest {

    private static final String EMAIL = "agente.inicial@exemplo.dev";
    private static final String PASSWORD = "senha-do-agente-321";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private AgentBootstrapService bootstrapService;

    @Test
    void scn_rnf04_11_startupCreatesAgentThatCanLogIn() throws Exception {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT role, active, token_version, password_hash, purpose_term_version, purpose_term_accepted_at "
                        + "FROM users WHERE email = ?", EMAIL);
        assertThat(row).containsEntry("role", "AGENT").containsEntry("active", true)
                .containsEntry("token_version", 0);
        assertThat(row.get("purpose_term_version")).isNull();
        assertThat(row.get("purpose_term_accepted_at")).isNull();
        assertThat(passwordEncoder.matches(PASSWORD, (String) row.get("password_hash"))).isTrue();

        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        api.login(EMAIL, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("AGENT"));
        mockMvc.perform(get("/api/agent/test/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + api.token(EMAIL, PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void scn_rnf04_12_runningAgainNeitherDuplicatesNorChangesPassword() throws Exception {
        String hashBefore = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, EMAIL);

        bootstrapService.run(null);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, EMAIL))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, EMAIL))
                .isEqualTo(hashBefore);
    }

    @Test
    void scn_rnf04_16_startupLogsHideEmailAndPassword(CapturedOutput output) {
        bootstrapService.run(null);

        assertThat(output.getAll())
                .contains("Conta de agente inicial já existente")
                .doesNotContain(EMAIL, "Agente.Inicial@Exemplo.DEV", PASSWORD);
    }
}
