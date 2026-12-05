package com.denguard.analysis;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Sem chave do worker configurada, a API sobe e {@code /api/internal/**} fica fechada (T1.10, SCN-RF09-17).
 */
@SpringBootTest(properties = "denguard.analysis.worker-key=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class WorkerKeyMissingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void scn_rf09_17_withoutConfiguredKeyInternalRoutesAlwaysReturn401() throws Exception {
        for (String key : new String[] {"", "qualquer-valor-com-mais-de-32-caracteres-xxxx"}) {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/internal/analyses/claim")
                            .header(WorkerCredentialIntegrationTest.WORKER_KEY_HEADER, key))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }
}
