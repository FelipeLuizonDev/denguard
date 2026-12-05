package com.denguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Prova que o esqueleto sobe contra um PostgreSQL 16 real, aplica as migrations
 * e mantém o Spring Security ativo (T0.01).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class FoundationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Environment environment;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void scn_rnf15_1_contextLoadsWithPostgres() {
        String version = jdbc.queryForObject("SHOW server_version", String.class);

        assertThat(version).startsWith("16.");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    void scn_rnf15_2_flywayAppliesSchemaAndDevSeed() {
        List<Map<String, Object>> applied = jdbc.queryForList(
                "SELECT version, description, success FROM flyway_schema_history"
                        + " WHERE version IS NOT NULL ORDER BY installed_rank");

        assertThat(applied)
                .extracting(row -> row.get("version"), row -> row.get("description"), row -> row.get("success"))
                .containsExactly(
                        tuple("1", "initial schema", true),
                        tuple("2", "dev seed region", true),
                        tuple("3", "regions bounds check", true),
                        tuple("4", "dev regions split", true),
                        tuple("5", "ai analyses", true));
        assertThat(environment.getProperty("spring.flyway.locations"))
                .isEqualTo("classpath:db/migration,classpath:db/dev");
    }

    @Test
    void scn_rnf15_3_initialSchemaAndDevRegionExist() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);
        Integer americana = jdbc.queryForObject(
                "SELECT count(*) FROM regions WHERE name LIKE 'Americana %'", Integer.class);

        assertThat(tables).contains("users", "regions", "reports", "status_history", "ai_analyses");
        assertThat(americana).isEqualTo(4);
    }

    @Test
    void scn_rnf15_4_requestWithoutCredentialsReturns401() throws Exception {
        mockMvc.perform(get("/api/qualquer-rota")).andExpect(status().isUnauthorized());
    }
}
