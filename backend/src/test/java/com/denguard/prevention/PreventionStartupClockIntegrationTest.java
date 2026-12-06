package com.denguard.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A conferência de datas do pacote usa o relógio do sistema, não o relógio de negócio (T1.13, P7): um
 * relógio de teste anterior à revisão do conteúdo não pode impedir a aplicação de subir.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class PreventionStartupClockIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Test
    void scn_rf12_6_businessClockBeforeReviewDoesNotBlockStartup() throws Exception {
        assertThat(clock.instant()).isBefore(Instant.parse("2026-12-05T00:00:00Z"));

        mockMvc.perform(get("/api/public/prevention")).andExpect(status().isOk());
    }
}
