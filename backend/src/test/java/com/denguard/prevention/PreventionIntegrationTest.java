package com.denguard.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Conteúdo de prevenção público (RF12, T1.13).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PreventionIntegrationTest {

    private static final String LIST = "/api/public/prevention";
    private static final String ARTICLE = "/api/public/prevention/eliminate-breeding-sites";
    private static final String CACHE = "public, max-age=3600";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PurposeTermService purposeTermService;

    @Test
    void scn_rf12_1_listIsPublicLightAndCacheable() throws Exception {
        mockMvc.perform(get(LIST))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, CACHE))
                .andExpect(jsonPath("$.contentVersion").value("2026-12-v1"))
                .andExpect(jsonPath("$.articles.length()").value(5))
                .andExpect(jsonPath("$.articles[*].slug").value(contains(
                        "what-is-dengue", "eliminate-breeding-sites", "personal-protection", "warning-signs",
                        "how-to-report")))
                .andExpect(jsonPath("$.articles[0].title").isNotEmpty())
                .andExpect(jsonPath("$.articles[0].summary").isNotEmpty())
                .andExpect(jsonPath("$.articles[0].reviewedAt").value("2026-12-05"))
                .andExpect(jsonPath("$.articles[0].sections").doesNotExist())
                .andExpect(jsonPath("$.articles[0].sources").doesNotExist())
                .andExpect(jsonPath("$.articles[0].category").doesNotExist());
    }

    @Test
    void scn_rf12_2_articleHasSectionsAndSources() throws Exception {
        mockMvc.perform(get(ARTICLE))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, CACHE))
                .andExpect(jsonPath("$.contentVersion").value("2026-12-v1"))
                .andExpect(jsonPath("$.slug").value("eliminate-breeding-sites"))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.sections[0].heading").isNotEmpty())
                .andExpect(jsonPath("$.sections[0].paragraphs").isArray())
                .andExpect(jsonPath("$.sections[0].items").isArray())
                .andExpect(jsonPath("$.sources[0].publisher").value("Ministério da Saúde"))
                .andExpect(jsonPath("$.sources[0].url").value(startsWith("https://www.gov.br/")))
                .andExpect(jsonPath("$.sources[0].accessedAt").value("2026-12-05"))
                .andExpect(jsonPath("$.reviewedAt").value("2026-12-05"))
                .andExpect(jsonPath("$.category").doesNotExist());
    }

    @Test
    void scn_rf12_2_platformArticleSourceHasNoUrl() throws Exception {
        mockMvc.perform(get(LIST + "/how-to-report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[0].publisher").value("Equipe Denguard"))
                .andExpect(jsonPath("$.sources[0].url").doesNotExist());
    }

    @Test
    void scn_rf12_3_unknownOrMalformedSlugReturns404() throws Exception {
        for (String slug : new String[] {"unknown-article", "Bad_Slug", "a".repeat(61)}) {
            mockMvc.perform(get(LIST + "/" + slug))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404))
                    .andExpect(jsonPath("$.code").value("PREVENTION_ARTICLE_NOT_FOUND"))
                    .andExpect(jsonPath("$.message").value("Artigo de prevenção não encontrado."))
                    .andExpect(jsonPath("$.fields").isMap())
                    .andExpect(jsonPath("$.requestId").isNotEmpty());
        }
    }

    @Test
    void scn_rf12_7_writeMethodsReturn405() throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post(LIST), put(LIST), delete(LIST), post(ARTICLE), put(ARTICLE), delete(ARTICLE)}) {
            mockMvc.perform(request)
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        }
    }

    @Test
    void scn_rf12_7_tokenDoesNotChangeTheResponse() throws Exception {
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        String email = "prevention-" + UUID.randomUUID() + "@example.com";
        api.register("Cidadã Teste", email, "senha-forte-123");
        String token = api.token(email, "senha-forte-123");

        for (String path : new String[] {LIST, ARTICLE}) {
            String anonymous = body(mockMvc.perform(get(path)));
            String authenticated = body(mockMvc.perform(get(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)));
            assertThat(authenticated).isEqualTo(anonymous);
        }
    }

    private static String body(ResultActions result) throws Exception {
        return result.andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }
}
