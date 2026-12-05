package com.denguard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.config.DenguardProperties;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import com.denguard.support.TestTokens;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Rotas públicas não dependem de quem pede (T1.09, P3): token válido, vencido ou inválido dá a mesma resposta
 * que nenhum token. As rotas protegidas continuam recusando token inválido.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PublicRouteTokenIntegrationTest {

    private static final String PASSWORD = "senha-forte-123";
    private static final String REGION_ID = "00000000-0000-0000-0000-000000000001";
    private static final List<String> PUBLIC_ROUTES =
            List.of("/api/public/map", "/api/public/purpose-term", "/api/public/regions");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PurposeTermService purposeTermService;

    @Autowired
    private DenguardProperties properties;

    private final List<String> validTokens = new ArrayList<>();
    private String citizenToken;
    private String citizenId;

    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        for (String role : List.of("CITIZEN", "AGENT", "ADMIN")) {
            String email = "publica." + role.toLowerCase() + "@exemplo.dev";
            api.register("Pessoa Teste", email, PASSWORD);
            jdbcTemplate.update("UPDATE users SET role = ? WHERE email = ?", role, email);
            validTokens.add(api.token(email, PASSWORD));
        }
        citizenToken = validTokens.get(0);
        citizenId = jdbcTemplate.queryForObject("SELECT id::text FROM users WHERE email = ?", String.class,
                "publica.citizen@exemplo.dev");
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                INSERT INTO reports (id, public_id, user_id, region_id, description, latitude, longitude, status,
                                     photo_key, created_at, updated_at, version)
                VALUES (?, ?, ?::uuid, ?::uuid, 'Pneus com água parada no quintal.', -22.7391, -47.3312,
                        'REGISTERED', ?, ?, ?, 0)
                """, UUID.randomUUID(), UUID.randomUUID(), citizenId, REGION_ID, UUID.randomUUID() + ".jpg",
                now, now);
    }

    /** Outros testes apagam usuários; denúncias que sobrassem bloqueariam essa limpeza (chave estrangeira). */
    @AfterEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM status_history");
        jdbcTemplate.update("DELETE FROM reports");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void scn_rf04_6_validTokenOfAnyRoleGetsTheAnonymousResponse() throws Exception {
        for (String route : PUBLIC_ROUTES) {
            String anonymous = body(get(route, null).andExpect(status().isOk()));
            for (String token : validTokens) {
                assertThat(body(get(route, "Bearer " + token).andExpect(status().isOk()))).isEqualTo(anonymous);
            }
        }
    }

    @Test
    void scn_rf04_6_expiredOrInvalidTokenIsIgnoredOnPublicRoutes() throws Exception {
        Instant twoHoursAgo = Instant.now().minus(Duration.ofHours(2));
        String expired = TestTokens.sign(TestTokens.validClaims(citizenId, "CITIZEN", 0, twoHoursAgo).build(),
                properties.jwt().secret());
        List<String> headers = List.of(
                "Bearer " + expired,
                "Bearer " + TestTokens.tamperSignature(citizenToken),
                "Bearer nao-e-um-jwt",
                "Bearer ");

        for (String route : PUBLIC_ROUTES) {
            String anonymous = body(get(route, null).andExpect(status().isOk()));
            for (String header : headers) {
                assertThat(body(get(route, header).andExpect(status().isOk()))).isEqualTo(anonymous);
            }
        }
    }

    @Test
    void scn_rf04_6_protectedRoutesStillRejectInvalidToken() throws Exception {
        get("/api/reports/mine", "Bearer nao-e-um-jwt")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        get("/api/reports/mine", "Bearer " + TestTokens.tamperSignature(citizenToken))
                .andExpect(status().isUnauthorized());
        get("/api/reports/mine", "Bearer " + citizenToken).andExpect(status().isOk());
    }

    private ResultActions get(String route, String authorization) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get(route);
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
