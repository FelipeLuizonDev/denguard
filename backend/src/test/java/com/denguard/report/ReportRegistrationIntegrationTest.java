package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.config.DenguardProperties;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.MutableClock;
import com.denguard.support.MutableClockConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * Registro de denúncia pela rota, com banco e pasta de fotos reais (T1.06).
 * Usa a região de desenvolvimento "Americana Sudoeste" (db/dev/V2).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class ReportRegistrationIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String DESCRIPTION = "Pneus com água parada no terreno ao lado da escola.";
    private static final double LAT = -22.739;
    private static final double LON = -47.331;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private DenguardProperties properties;

    @Autowired
    private MutableClock clock;

    private ApiTestClient api;
    private String citizenToken;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(MutableClockConfiguration.START);
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        citizenToken = userWithRole("cidadao.denuncia@exemplo.dev", "CITIZEN");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf03_1_citizenRegistersReportWithPhoto() throws Exception {
        long photosBefore = photoCount();

        String body = register(citizenToken, data("  " + DESCRIPTION + "  ", LAT, LON), jpeg())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.region.id").value("00000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$.region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.description").value(DESCRIPTION))
                .andExpect(jsonPath("$.latitude").value(LAT))
                .andExpect(jsonPath("$.longitude").value(LON))
                .andExpect(jsonPath("$.createdAt").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.photoKey").doesNotExist())
                .andExpect(jsonPath("$.publicId").doesNotExist())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT r.*, u.email FROM reports r JOIN users u ON u.id = r.user_id WHERE r.id = ?::uuid", id);
        assertThat(row.get("email")).isEqualTo("cidadao.denuncia@exemplo.dev");
        assertThat(row.get("public_id").toString()).isNotEqualTo(id);
        assertThat(row.get("status")).isEqualTo("REGISTERED");
        assertThat(row.get("version")).isEqualTo(0L);
        assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(MutableClockConfiguration.START);
        assertThat(((Timestamp) row.get("updated_at")).toInstant()).isEqualTo(MutableClockConfiguration.START);
        assertThat(photoDir().resolve((String) row.get("photo_key"))).exists();
        assertThat(photoCount()).isEqualTo(photosBefore + 1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM status_history", Long.class)).isZero();
    }

    @Test
    void scn_rf03_1_locationHeaderPointsToReport() throws Exception {
        String body = register(citizenToken, data(DESCRIPTION, LAT, LON), jpeg())
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");

        register(citizenToken, data(DESCRIPTION, LAT, LON), jpeg())
                .andExpect(header().string(HttpHeaders.LOCATION, org.hamcrest.Matchers.endsWith("/api/reports/"
                        + jdbcTemplate.queryForObject("SELECT id FROM reports WHERE id <> ?::uuid", String.class, id))));
    }

    @Test
    void scn_rf03_2_missingPhotoIsFieldError() throws Exception {
        register(citizenToken, data(DESCRIPTION, LAT, LON), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.photo").value("é obrigatória"));
        assertNoReports();
    }

    @Test
    void scn_rf03_3_nonImagePhotoIsInvalid() throws Exception {
        long photosBefore = photoCount();

        register(citizenToken, data(DESCRIPTION, LAT, LON), "isto não é imagem".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHOTO"));
        assertNoReports();
        assertThat(photoCount()).isEqualTo(photosBefore);
    }

    @Test
    void scn_rf03_4_invalidOrMissingCoordinatesAreFieldErrors() throws Exception {
        register(citizenToken, data(DESCRIPTION, 91, LON), jpeg())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.latitude").value("deve estar entre -90 e 90"));

        register(citizenToken, "{\"description\":\"" + DESCRIPTION + "\"}", jpeg())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.latitude").value("é obrigatório"))
                .andExpect(jsonPath("$.fields.longitude").value("é obrigatório"));
        assertNoReports();
    }

    @Test
    void scn_rf03_5_pointOutsideServiceAreaStoresNothing() throws Exception {
        long photosBefore = photoCount();

        register(citizenToken, data(DESCRIPTION, -23.550, -46.633), jpeg())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OUTSIDE_SERVICE_AREA"))
                .andExpect(jsonPath("$.message").value("O local informado está fora da área atendida."));
        assertNoReports();
        assertThat(photoCount()).isEqualTo(photosBefore);
    }

    @Test
    void scn_rf03_6_descriptionBoundsThroughTheRoute() throws Exception {
        for (String invalid : new String[] {"", "         ", "123456789", "a".repeat(1001), "Pneus com\u0007 água"}) {
            register(citizenToken, data(invalid, LAT, LON), jpeg())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fields.description").exists());
        }
        register(citizenToken, data("123456789", LAT, LON), jpeg())
                .andExpect(jsonPath("$.fields.description").value("deve ter entre 10 e 1000 caracteres"));
        assertNoReports();

        register(citizenToken, data("1234567890", LAT, LON), jpeg()).andExpect(status().isCreated());
        register(citizenToken, data("🦟".repeat(1000), LAT, LON), jpeg()).andExpect(status().isCreated());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reports", Long.class)).isEqualTo(2);
    }

    @Test
    void scn_rf03_7_onlyCitizensCanRegister() throws Exception {
        String agentToken = userWithRole("agente.denuncia@exemplo.dev", "AGENT");
        String adminToken = userWithRole("admin.denuncia@exemplo.dev", "ADMIN");

        for (String token : new String[] {agentToken, adminToken}) {
            register(token, data(DESCRIPTION, LAT, LON), jpeg())
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        register(null, data(DESCRIPTION, LAT, LON), jpeg())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertNoReports();
    }

    @Test
    void scn_rf03_14_allFieldErrorsReturnedTogether() throws Exception {
        long photosBefore = photoCount();

        register(citizenToken, data("curta", LAT, 181), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.description").value("deve ter entre 10 e 1000 caracteres"))
                .andExpect(jsonPath("$.fields.longitude").value("deve estar entre -180 e 180"))
                .andExpect(jsonPath("$.fields.photo").value("é obrigatória"))
                .andExpect(jsonPath("$.fields.latitude").doesNotExist());
        assertThat(photoCount()).isEqualTo(photosBefore);
    }

    @Test
    void scn_rf03_15_malformedOrWrongTypeDataPart() throws Exception {
        register(citizenToken, "{\"description\": ", jpeg())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        MockMultipartHttpServletRequestBuilder request = multipart("/api/reports");
        request.file(new MockMultipartFile("data", "", MediaType.TEXT_PLAIN_VALUE,
                data(DESCRIPTION, LAT, LON).getBytes(StandardCharsets.UTF_8)));
        request.file(new MockMultipartFile("photo", "foto.jpg", MediaType.IMAGE_JPEG_VALUE, jpeg()));
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + citizenToken);
        mockMvc.perform(request)
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        assertNoReports();
    }

    @Test
    void scn_rf03_17_authorAlwaysComesFromToken() throws Exception {
        String otherToken = userWithRole("outro.cidadao@exemplo.dev", "CITIZEN");
        String otherId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = 'outro.cidadao@exemplo.dev'", String.class);

        String forged = "{\"description\":\"" + DESCRIPTION + "\",\"latitude\":" + LAT + ",\"longitude\":" + LON
                + ",\"userId\":\"" + otherId + "\",\"status\":\"RESOLVED\"}";
        register(citizenToken, forged, jpeg()).andExpect(status().isCreated());
        register(otherToken, data(DESCRIPTION, LAT, LON), jpeg()).andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForList(
                "SELECT u.email || ':' || r.status FROM reports r JOIN users u ON u.id = r.user_id ORDER BY u.email",
                String.class))
                .containsExactly("cidadao.denuncia@exemplo.dev:REGISTERED", "outro.cidadao@exemplo.dev:REGISTERED");
    }

    // ---------- apoio ----------

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private ResultActions register(String token, String json, byte[] photo) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/reports");
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8)));
        if (photo != null) {
            request.file(new MockMultipartFile("photo", "foto.jpg", MediaType.IMAGE_JPEG_VALUE, photo));
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private static String data(String description, double latitude, double longitude) {
        return "{\"description\":\"" + description.replace("\u0007", "\\u0007") + "\",\"latitude\":" + latitude
                + ",\"longitude\":" + longitude + "}";
    }

    static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    private Path photoDir() {
        return Path.of(properties.storage().dir());
    }

    private long photoCount() throws IOException {
        try (Stream<Path> files = Files.list(photoDir())) {
            return files.count();
        }
    }

    private void assertNoReports() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reports", Long.class)).isZero();
    }
}
