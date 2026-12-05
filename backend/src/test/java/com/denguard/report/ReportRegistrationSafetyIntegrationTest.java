package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.config.DenguardProperties;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.report.repository.ReportRepository;
import com.denguard.support.ApiTestClient;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Registro de denúncia: remoção da foto quando a gravação falha e logs sem dado pessoal (T1.06).
 */
@SpringBootTest
// Sem o dump do MockMvc em falhas: ele traria e-mail e senha do setUp para a captura de saída do SCN-RF03-16.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ReportRegistrationSafetyIntegrationTest {

    private static final String EMAIL = "cidadao.seguranca@exemplo.dev";
    private static final String PASSWORD = "senha-forte-123";
    private static final String DESCRIPTION = "Caixa d'água aberta na Rua das Flores 123, casa da Dona Maria.";
    private static final double LAT = -22.7391234;
    private static final double LON = -47.3312345;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private DenguardProperties properties;

    @MockitoSpyBean
    private ReportRepository reportRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        api.register("Pessoa Teste", EMAIL, PASSWORD);
        token = api.token(EMAIL, PASSWORD);
    }

    @AfterEach
    void cleanDatabase() {
        reset(reportRepository);
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf03_8_saveFailureRemovesStoredPhoto() throws Exception {
        doThrow(new IllegalStateException("falha ao gravar (simulada)")).when(reportRepository).save(any());
        long photosBefore = photoCount();

        register()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertThat(photoCount()).isEqualTo(photosBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reports", Long.class)).isZero();
    }

    @Test
    void scn_rf03_8_commitFailureRemovesStoredPhoto() throws Exception {
        doAnswer(invocation -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    throw new IllegalStateException("falha no commit (simulada)");
                }
            });
            // O repositório é uma interface (proxy JDK): callRealMethod() falharia antes do commit.
            entityManager.persist(invocation.getArgument(0));
            return invocation.getArgument(0);
        }).when(reportRepository).save(any());
        long photosBefore = photoCount();

        register().andExpect(status().isInternalServerError());

        assertThat(photoCount()).isEqualTo(photosBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reports", Long.class)).isZero();
    }

    @Test
    void scn_rf03_16_logsHaveIdAndPhotoKeyButNoPersonalData(CapturedOutput output) throws Exception {
        register().andExpect(status().isCreated());

        String id = jdbcTemplate.queryForObject("SELECT id FROM reports", String.class);
        String photoKey = jdbcTemplate.queryForObject("SELECT photo_key FROM reports", String.class);
        assertThat(output.getOut())
                .contains("Denúncia registrada").contains(id).contains(photoKey)
                .doesNotContain("Rua das Flores").doesNotContain("Dona Maria")
                .doesNotContain("22.7391234").doesNotContain("47.3312345")
                .doesNotContain(EMAIL);
    }

    private ResultActions register() throws Exception {
        String json = "{\"description\":\"" + DESCRIPTION + "\",\"latitude\":" + LAT + ",\"longitude\":" + LON + "}";
        var request = multipart("/api/reports");
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8)));
        request.file(new MockMultipartFile("photo", "foto.jpg", MediaType.IMAGE_JPEG_VALUE,
                ReportRegistrationIntegrationTest.jpeg()));
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return mockMvc.perform(request);
    }

    private long photoCount() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(properties.storage().dir()))) {
            return files.count();
        }
    }
}
