package com.denguard.photo;

import static org.assertj.core.api.Assertions.assertThat;

import com.denguard.TestcontainersConfiguration;
import com.denguard.purposeterm.service.PurposeTermService;
import com.denguard.support.ApiTestClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Limite de upload com o servidor de verdade (Tomcat), pois o MockMvc não aplica o limite do multipart
 * nem o descarte do corpo excedente (T1.05, SCN-RNF11-14).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PhotoUploadLimitIntegrationTest {

    private static final int MB = 1024 * 1024;

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PurposeTermService purposeTermService;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        ApiTestClient api = new ApiTestClient(mockMvc, purposeTermService.currentVersion());
        String email = "upload-" + UUID.randomUUID() + "@exemplo.dev";
        api.register("Pessoa Teste", email, "senha-forte-123");
        token = api.token(email, "senha-forte-123");
    }

    @Test
    void scn_rnf11_14_uploadWithinLimitReachesTheRoute() throws Exception {
        Response response = upload(1024);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("1024");
    }

    @Test
    void scn_rnf11_14_uploadOverFiveMegabytesReturns413PhotoTooLarge() throws Exception {
        for (int size : new int[] {5 * MB + 1024, 8 * MB}) {
            Response response = upload(size);

            assertThat(response.status()).as("%d bytes", size).isEqualTo(413);
            assertThat(response.body()).as("%d bytes", size)
                    .contains("\"code\":\"PHOTO_TOO_LARGE\"")
                    .contains("A foto deve ter no máximo 5 MB.");
        }
    }

    private record Response(int status, String body) {
    }

    private Response upload(int size) throws IOException {
        String boundary = "denguard-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"photo\"; filename=\"foto.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(new byte[size]);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        byte[] payload = body.toByteArray();

        HttpURLConnection connection = (HttpURLConnection)
                URI.create("http://localhost:" + port + "/api/test/upload").toURL().openConnection();
        try {
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(30_000);
            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setFixedLengthStreamingMode(payload.length);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = stream == null ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return new Response(status, text);
        } finally {
            connection.disconnect();
        }
    }
}
