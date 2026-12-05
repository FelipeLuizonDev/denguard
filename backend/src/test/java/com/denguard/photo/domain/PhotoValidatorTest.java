package com.denguard.photo.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Validação e regravação da foto (T1.05), sem Spring. As imagens são geradas no próprio teste.
 */
class PhotoValidatorTest {

    private static final String SECRET = "GPS-22.7391-47.3312-CASA";

    private final PhotoValidator validator = new PhotoValidator();

    @Test
    void scn_rnf11_1_validJpegAndPngAreAcceptedAndReencoded() throws IOException {
        SanitizedPhoto jpeg = validator.sanitize(encode(image(40, 30), "jpg"));
        SanitizedPhoto png = validator.sanitize(encode(image(40, 30), "png"));

        assertThat(jpeg.format()).isEqualTo(PhotoFormat.JPEG);
        assertThat(png.format()).isEqualTo(PhotoFormat.PNG);
        for (SanitizedPhoto photo : new SanitizedPhoto[] {jpeg, png}) {
            assertThat(photo.width()).isEqualTo(40);
            assertThat(photo.height()).isEqualTo(30);
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(photo.content()));
            assertThat(decoded.getWidth()).isEqualTo(40);
            assertThat(decoded.getHeight()).isEqualTo(30);
        }
        assertThat(PhotoFormat.JPEG.extension()).isEqualTo("jpg");
        assertThat(PhotoFormat.PNG.extension()).isEqualTo("png");
    }

    @Test
    void scn_rnf11_1_formatComesFromContentNotFromName() throws IOException {
        // O validador nem recebe o nome: um PNG "foto.jpg" continua PNG.
        assertThat(validator.sanitize(encode(image(10, 10), "png")).format()).isEqualTo(PhotoFormat.PNG);
    }

    @Test
    void scn_rnf11_6_nonImagesAndUnsupportedFormatsAreInvalid() throws IOException {
        byte[] random = new byte[2048];
        new Random(42).nextBytes(random);
        byte[] text = "isto não é uma imagem".getBytes(StandardCharsets.UTF_8);
        byte[] gif = encode(image(10, 10), "gif");
        byte[] webp = concat("RIFF".getBytes(StandardCharsets.US_ASCII), new byte[] {30, 0, 0, 0},
                "WEBPVP8 ".getBytes(StandardCharsets.US_ASCII), new byte[22]);
        byte[] jpeg = encode(image(200, 200), "jpg");
        byte[] truncatedJpeg = Arrays.copyOf(jpeg, jpeg.length / 2);
        byte[] png = encode(image(200, 200), "png");
        byte[] truncatedPng = Arrays.copyOf(png, png.length / 2);

        for (byte[] invalid : new byte[][] {random, text, gif, webp, new byte[0], truncatedJpeg, truncatedPng}) {
            assertRejected(invalid, PhotoRejectedException.Reason.INVALID);
        }
    }

    @Test
    void scn_rnf11_7_photoOverFiveMegabytesIsTooLarge() {
        byte[] overLimit = new byte[(int) PhotoValidator.MAX_BYTES + 1];
        System.arraycopy(PNG_SIGNATURE, 0, overLimit, 0, PNG_SIGNATURE.length);
        assertRejected(overLimit, PhotoRejectedException.Reason.TOO_LARGE);

        byte[] atLimit = new byte[(int) PhotoValidator.MAX_BYTES];
        System.arraycopy(PNG_SIGNATURE, 0, atLimit, 0, PNG_SIGNATURE.length);
        assertRejected(atLimit, PhotoRejectedException.Reason.INVALID);

        assertThat(PhotoValidator.MAX_BYTES).isEqualTo(5L * 1024 * 1024);
    }

    @Test
    void scn_rnf11_8_hugeDimensionsAreRejectedWithoutDecoding() {
        byte[] bomb = concat(PNG_SIGNATURE, ihdr(100_000, 100_000), chunk("IEND", new byte[0]));

        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> assertRejected(bomb, PhotoRejectedException.Reason.INVALID));
    }

    @Test
    void scn_rnf11_8_dimensionLimitIs4096Pixels() throws IOException {
        assertRejected(encode(image(4097, 1), "png"), PhotoRejectedException.Reason.INVALID);
        assertRejected(encode(image(1, 4097), "png"), PhotoRejectedException.Reason.INVALID);

        SanitizedPhoto largest = validator.sanitize(encode(image(4096, 4096), "png"));
        assertThat(largest.width()).isEqualTo(4096);
        assertThat(largest.height()).isEqualTo(4096);
    }

    @Test
    void scn_rnf11_9_exifFromJpegIsRemoved() throws IOException {
        byte[] jpeg = encode(image(60, 40), "jpg");
        byte[] withExif = withExifInsteadOfJfif(jpeg);
        assertThat(contains(withExif, "Exif")).isTrue();
        assertThat(contains(withExif, SECRET)).isTrue();

        SanitizedPhoto photo = validator.sanitize(withExif);

        assertThat(photo.format()).isEqualTo(PhotoFormat.JPEG);
        assertThat(contains(photo.content(), "Exif")).isFalse();
        assertThat(contains(photo.content(), SECRET)).isFalse();
    }

    @Test
    void scn_rnf11_9_textChunksFromPngAreRemoved() throws IOException {
        byte[] png = encode(image(60, 40), "png");
        byte[] text = concat("Location".getBytes(StandardCharsets.ISO_8859_1), new byte[] {0},
                SECRET.getBytes(StandardCharsets.ISO_8859_1));
        // Insere o bloco tEXt logo depois do IHDR (assinatura 8 + IHDR 25 bytes).
        byte[] withText = concat(Arrays.copyOf(png, 33), chunk("tEXt", text),
                Arrays.copyOfRange(png, 33, png.length));
        assertThat(contains(withText, SECRET)).isTrue();

        SanitizedPhoto photo = validator.sanitize(withText);

        assertThat(contains(photo.content(), SECRET)).isFalse();
        assertThat(contains(photo.content(), "tEXt")).isFalse();
    }

    @Test
    void sanitizedPhotoToStringHidesContent() throws IOException {
        SanitizedPhoto photo = validator.sanitize(encode(image(10, 10), "png"));

        assertThat(photo.toString()).contains("PNG").contains("10").doesNotContain("[B@");
    }

    // ---------- apoio ----------

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private void assertRejected(byte[] content, PhotoRejectedException.Reason reason) {
        assertThatThrownBy(() -> validator.sanitize(content))
                .isInstanceOfSatisfying(PhotoRejectedException.class, e -> assertThat(e.reason()).isEqualTo(reason));
    }

    private static BufferedImage image(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(30, 120, 60));
        graphics.fillRect(0, 0, width, height);
        graphics.setColor(Color.ORANGE);
        graphics.fillOval(0, 0, Math.max(1, width / 2), Math.max(1, height / 2));
        graphics.dispose();
        return image;
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    /** Troca o segmento JFIF (APP0) por um EXIF (APP1) com texto secreto, como fazem as câmeras de celular. */
    private static byte[] withExifInsteadOfJfif(byte[] jpeg) {
        assertThat(jpeg[2] & 0xFF).isEqualTo(0xFF);
        assertThat(jpeg[3] & 0xFF).isEqualTo(0xE0);
        int app0Length = ((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF);
        byte[] rest = Arrays.copyOfRange(jpeg, 4 + app0Length, jpeg.length);

        byte[] payload = concat("Exif".getBytes(StandardCharsets.US_ASCII), new byte[] {0, 0},
                // Cabeçalho TIFF little-endian, IFD0 sem entradas, seguido do texto secreto.
                new byte[] {'I', 'I', 42, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                SECRET.getBytes(StandardCharsets.US_ASCII));
        int length = payload.length + 2;
        byte[] app1 = concat(new byte[] {(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length}, payload);
        return concat(new byte[] {(byte) 0xFF, (byte) 0xD8}, app1, rest);
    }

    private static byte[] ihdr(int width, int height) {
        ByteBuffer data = ByteBuffer.allocate(13);
        data.putInt(width).putInt(height).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        return chunk("IHDR", data.array());
    }

    private static byte[] chunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length)
                .putInt(data.length).put(typeBytes).put(data).putInt((int) crc.getValue()).array();
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    private static boolean contains(byte[] content, String text) {
        return new String(content, StandardCharsets.ISO_8859_1).contains(text);
    }
}
