package com.denguard.region;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.region.domain.GeoPoint;
import com.denguard.region.service.RegionService;
import com.denguard.shared.error.ApiErrorFactory;
import com.denguard.shared.error.ApiErrorResponse;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Regiões com o banco real: atribuição por coordenada, rota pública e restrição da V3 (T1.04).
 * Usa as regiões de desenvolvimento: quatro quadrantes fictícios de Americana (db/dev/V4, T1.10).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RegionIntegrationTest {

    private static final String SOUTHWEST_ID = "00000000-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RegionService regionService;

    @Autowired
    private ApiErrorFactory apiErrorFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void scn_rf03_11_pointInAmericanaIsAssignedAndPointInSaoPauloIsOutsideArea() {
        assertThat(regionService.locate(new GeoPoint(-22.739, -47.331)).getName()).isEqualTo("Americana Sudoeste");

        assertThatThrownBy(() -> regionService.locate(new GeoPoint(-23.550, -46.633)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.OUTSIDE_SERVICE_AREA));

        ApiErrorResponse error = apiErrorFactory.create(ErrorCode.OUTSIDE_SERVICE_AREA);
        assertThat(error.status()).isEqualTo(400);
        assertThat(error.message()).isEqualTo("O local informado está fora da área atendida.");
    }

    @Test
    void scn_rf03_12_publicRegionsListedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/public/regions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[3].id").value(SOUTHWEST_ID))
                .andExpect(jsonPath("$[3].name").value("Americana Sudoeste"))
                .andExpect(jsonPath("$[3].bounds.latMin").value(-22.80))
                .andExpect(jsonPath("$[3].bounds.latMax").value(-22.735))
                .andExpect(jsonPath("$[3].bounds.lonMin").value(-47.40))
                .andExpect(jsonPath("$[3].bounds.lonMax").value(-47.32));
    }

    @Test
    void scn_rf03_13_databaseRejectsInvertedOrOutOfRangeBounds() {
        String insert = "INSERT INTO regions (id, name, lat_min, lat_max, lon_min, lon_max) VALUES (?, ?, ?, ?, ?, ?)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, UUID.randomUUID(), "Invertida", 1.0, -1.0, -1.0, 1.0))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, UUID.randomUUID(), "Plana", -1.0, 1.0, 0.0, 0.0))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, UUID.randomUUID(), "Fora", 80.0, 95.0, -1.0, 1.0))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM regions", Integer.class)).isEqualTo(4);
    }

    @Test
    void scn_rf03_18_devRegionsSplitTheAreaIntoFourZones() throws Exception {
        mockMvc.perform(get("/api/public/regions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains(
                        "Americana Nordeste", "Americana Noroeste", "Americana Sudeste", "Americana Sudoeste")));

        assertThat(zoneOf(-22.70, -47.36)).isEqualTo("Americana Noroeste");
        assertThat(zoneOf(-22.70, -47.28)).isEqualTo("Americana Nordeste");
        assertThat(zoneOf(-22.77, -47.36)).isEqualTo("Americana Sudoeste");
        assertThat(zoneOf(-22.77, -47.28)).isEqualTo("Americana Sudeste");
        // Divisas internas: o limite mínimo pertence à zona, o máximo não (como na T1.04).
        assertThat(zoneOf(-22.735, -47.32)).isEqualTo("Americana Nordeste");
        assertThat(zoneOf(-22.7350001, -47.3200001)).isEqualTo("Americana Sudoeste");
        assertThat(zoneOf(-22.80, -47.40)).isEqualTo("Americana Sudoeste");
        // Borda externa norte e leste continua fora da área.
        for (GeoPoint outside : new GeoPoint[] {new GeoPoint(-22.67, -47.30), new GeoPoint(-22.70, -47.24)}) {
            assertThatThrownBy(() -> regionService.locate(outside))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.OUTSIDE_SERVICE_AREA));
        }
    }

    private String zoneOf(double latitude, double longitude) {
        return regionService.locate(new GeoPoint(latitude, longitude)).getName();
    }
}
