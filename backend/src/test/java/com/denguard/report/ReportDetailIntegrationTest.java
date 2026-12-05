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
import java.time.Duration;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * Detalhe e foto da denúncia, com autorização por dono e perfil (T1.07, RF08 e RNF04).
 * Denúncias criadas pela rota da T1.06, na região de desenvolvimento "Americana Sudoeste".
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
class ReportDetailIntegrationTest {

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
    private String citizenA;
    private String citizenB;
    private String agent;
    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(MutableClockConfiguration.START);
        cleanDatabase();
        api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        citizenA = userWithRole("cidadao.a@exemplo.dev", "CITIZEN");
        citizenB = userWithRole("cidadao.b@exemplo.dev", "CITIZEN");
        agent = userWithRole("agente.detalhe@exemplo.dev", "AGENT");
        admin = userWithRole("admin.detalhe@exemplo.dev", "ADMIN");
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf08_2_authorOpensOwnReport() throws Exception {
        String id = registerReport(citizenA);

        get("/api/reports/" + id, citizenA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.region.name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$.description").value(DESCRIPTION))
                .andExpect(jsonPath("$.latitude").value(LAT))
                .andExpect(jsonPath("$.longitude").value(LON))
                .andExpect(jsonPath("$.photoUrl").value("/api/reports/" + id + "/photo"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-04T13:00:00Z"))
                .andExpect(jsonPath("$.publicId").doesNotExist())
                .andExpect(jsonPath("$.photoKey").doesNotExist())
                .andExpect(jsonPath("$.authorId").doesNotExist())
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void scn_rf08_2_detailShowsCurrentStatus() throws Exception {
        String id = registerReport(citizenA);
        jdbcTemplate.update("UPDATE reports SET status = 'UNDER_REVIEW' WHERE id = ?::uuid", id);

        get("/api/reports/" + id, citizenA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
    }

    @Test
    void scn_rf08_3_unknownReportReturns404() throws Exception {
        String unknown = UUID.randomUUID().toString();

        for (String token : List.of(citizenA, agent)) {
            get("/api/reports/" + unknown, token)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
            get("/api/reports/" + unknown + "/photo", token)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
        }
        get("/api/reports/nao-e-uuid", citizenA)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void scn_rf08_6_authorDownloadsOwnPhoto() throws Exception {
        String id = registerReport(citizenA);
        byte[] stored = Files.readAllBytes(photoDir().resolve(photoKey(id)));

        byte[] body = get("/api/reports/" + id + "/photo", citizenA)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG_VALUE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(body).isEqualTo(stored);
        assertThat(new String(body, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void scn_rf08_6_pngPhotoKeepsItsType() throws Exception {
        String id = registerReport(citizenA, image("png"));

        get("/api/reports/" + id + "/photo", citizenA)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE));
    }

    @Test
    void scn_rf08_7_registrationReturnsWorkingPhotoUrl() throws Exception {
        String body = register(citizenA, image("jpg"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedAt").value("2026-12-04T13:00:00Z"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");
        String photoUrl = JsonPath.read(body, "$.photoUrl");

        assertThat(photoUrl).isEqualTo("/api/reports/" + id + "/photo");
        get(photoUrl, citizenA).andExpect(status().isOk());
    }

    @Test
    void scn_rnf04_3_otherCitizenCannotOpenReport() throws Exception {
        String id = registerReport(citizenA);

        get("/api/reports/" + id, citizenB)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.description").doesNotExist());
    }

    @Test
    void scn_rnf04_4_otherCitizenCannotDownloadPhotoButAgentCan() throws Exception {
        String id = registerReport(citizenA);

        get("/api/reports/" + id + "/photo", citizenB)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        get("/api/reports/" + id + "/photo", agent)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_JPEG_VALUE));
    }

    @Test
    void scn_rnf04_17_agentOpensAnyReportAndAdminCannot() throws Exception {
        String id = registerReport(citizenA);

        get("/api/reports/" + id, agent)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.authorId").doesNotExist());
        get("/api/reports/" + id, admin)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        get("/api/reports/" + id + "/photo", admin)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void scn_rnf04_17_missingOrExpiredTokenReturns401() throws Exception {
        String id = registerReport(citizenA);

        for (String path : List.of("/api/reports/" + id, "/api/reports/" + id + "/photo")) {
            get(path, null)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        clock.advance(Duration.ofMinutes(31));
        for (String path : List.of("/api/reports/" + id, "/api/reports/" + id + "/photo")) {
            get(path, citizenA)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    private String userWithRole(String email, String role) throws Exception {
        api.register("Pessoa Teste", email, PASSWORD);
        jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
        return api.token(email, PASSWORD);
    }

    private String registerReport(String token) throws Exception {
        return registerReport(token, image("jpg"));
    }

    private String registerReport(String token, byte[] photo) throws Exception {
        String body = register(token, photo)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.id");
    }

    private ResultActions register(String token, byte[] photo) throws Exception {
        String json = "{\"description\":\"" + DESCRIPTION + "\",\"latitude\":" + LAT + ",\"longitude\":" + LON + "}";
        MockMultipartHttpServletRequestBuilder request = multipart("/api/reports");
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8)));
        request.file(new MockMultipartFile("photo", "foto", MediaType.APPLICATION_OCTET_STREAM_VALUE, photo));
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return mockMvc.perform(request);
    }

    private ResultActions get(String path, String token) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get(path);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private static byte[] image(String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private String photoKey(String id) {
        return jdbcTemplate.queryForObject("SELECT photo_key FROM reports WHERE id = ?::uuid", String.class, id);
    }

    private Path photoDir() {
        return Path.of(properties.storage().dir());
    }
}
