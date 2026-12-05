package com.denguard.photo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.denguard.photo.domain.PhotoValidator;
import com.denguard.photo.repository.PhotoFileRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Caso de uso de guardar a foto: validar, regravar, gravar e traduzir a recusa em erro da API (T1.05).
 */
@ExtendWith(OutputCaptureExtension.class)
class PhotoServiceTest {

    @TempDir
    private Path dir;

    private PhotoService service;

    @BeforeEach
    void setUp() {
        service = new PhotoService(new PhotoValidator(), new PhotoFileRepository(dir));
    }

    @Test
    void scn_rnf11_10_storeSavesSanitizedPhotoAndReturnsKey() throws IOException {
        String key = service.store(png(20, 10));

        assertThat(key).endsWith(".png");
        assertThat(dir.resolve(key)).exists();
        assertThat(service.load(key)).isPresent();

        service.delete(key);
        assertThat(dir.resolve(key)).doesNotExist();
    }

    @Test
    void scn_rnf11_14_rejectedPhotosBecomeApiErrorsAndNothingIsSaved() throws IOException {
        assertThatThrownBy(() -> service.store("texto".getBytes()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_PHOTO));
        assertThatThrownBy(() -> service.store(new byte[(int) PhotoValidator.MAX_BYTES + 1]))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.PHOTO_TOO_LARGE));

        try (var files = Files.list(dir)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void scn_rnf11_15_logsHaveKeyFormatAndSizeButNoContent(CapturedOutput output) throws IOException {
        // O nome original do arquivo nunca chega ao serviço: a assinatura só recebe os bytes.
        String key = service.store(png(30, 20));

        assertThat(output.getOut()).contains(key).contains("PNG").contains("30x20").contains("bytes")
                .doesNotContain("[B@");
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
