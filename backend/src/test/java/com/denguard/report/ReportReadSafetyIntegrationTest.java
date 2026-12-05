package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.config.DenguardProperties;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import javax.imageio.ImageIO;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Leitura de denúncia: foto ausente no disco e logs de acesso negado sem dado pessoal (T1.07).
 */
@SpringBootTest
// Sem o dump do MockMvc em falhas: ele traria e-mail e senha do setUp para a captura de saída.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ReportReadSafetyIntegrationTest {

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

    private ApiTestClient api;
    private String tokenA;
    private String tokenB;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        tokenA = citizen("leitura.a@exemplo.dev");
        tokenB = citizen("leitura.b@exemplo.dev");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf08_8_missingPhotoFileReturns500AndLogsIdAndKey(CapturedOutput output) throws Exception {
        String id = registerReport(tokenA);
        String key = jdbcTemplate.queryForObject("SELECT photo_key FROM reports WHERE id = ?::uuid", String.class, id);
        Files.delete(Path.of(properties.storage().dir()).resolve(key));

        get("/api/reports/" + id + "/photo", tokenA)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        String errorLine = output.getAll().lines()
                .filter(line -> line.contains("ERROR") && line.contains(id))
                .findFirst().orElseThrow(() -> new AssertionError("sem log de erro com o ID da denúncia"));
        assertThat(errorLine).contains(key);
        // A denúncia continua legível; só a foto falha.
        get("/api/reports/" + id, tokenA).andExpect(status().isOk());
    }

    @Test
    void scn_rnf04_3_deniedAccessIsLoggedWithoutPersonalData(CapturedOutput output) throws Exception {
        String id = registerReport(tokenA);
        String userB = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class,
                "leitura.b@exemplo.dev").toString();
        int before = output.getAll().length();

        get("/api/reports/" + id, tokenB).andExpect(status().isForbidden());
        get("/api/reports/" + id + "/photo", tokenB).andExpect(status().isForbidden());

        String logs = output.getAll().substring(before);
        assertThat(logs.lines().filter(line -> line.contains("WARN") && line.contains(id) && line.contains(userB)))
                .hasSize(2);
        assertThat(logs).doesNotContain("Dona Maria").doesNotContain("Rua das Flores")
                .doesNotContain("22.7391234").doesNotContain("47.3312345")
                .doesNotContain("leitura.a@exemplo.dev").doesNotContain("leitura.b@exemplo.dev");
    }

    private String citizen(String email) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        return api.token(email, PASSWORD);
    }

    private String registerReport(String token) throws Exception {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), "jpg", jpeg);
        String json = "{\"description\":\"" + DESCRIPTION + "\",\"latitude\":" + LAT + ",\"longitude\":" + LON + "}";
        MockMultipartHttpServletRequestBuilder request = multipart("/api/reports");
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8)));
        request.file(new MockMultipartFile("photo", "foto.jpg", MediaType.IMAGE_JPEG_VALUE, jpeg.toByteArray()));
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        String body = mockMvc.perform(request).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.id");
    }

    private ResultActions get(String path, String token) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
