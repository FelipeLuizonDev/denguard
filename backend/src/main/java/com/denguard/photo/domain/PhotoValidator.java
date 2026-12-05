package com.denguard.photo.domain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * Confere a foto pelo conteúdo e a regrava sem metadados (RNF11). Usa só o {@code javax.imageio} do JDK.
 *
 * <p>Ordem das conferências, da mais barata para a mais cara:
 * <ol>
 *   <li>tamanho em bytes (até 5 MB);</li>
 *   <li>assinatura real (JPEG ou PNG);</li>
 *   <li>dimensões lidas do cabeçalho, sem decodificar os pixels (até 4096 px), o que barra a
 *       bomba de descompressão;</li>
 *   <li>decodificação completa, sem nenhum aviso de arquivo truncado ou corrompido;</li>
 *   <li>regravação só com os pixels: EXIF, XMP, comentários e blocos de texto ficam para trás.</li>
 * </ol>
 */
public class PhotoValidator {

    /** Tamanho máximo da foto: 5 MB. */
    public static final long MAX_BYTES = 5L * 1024 * 1024;

    /** Largura e altura máximas, em pixels. */
    public static final int MAX_DIMENSION = 4096;

    /** Qualidade da regravação em JPEG. */
    static final float JPEG_QUALITY = 0.85f;

    /**
     * @return a foto regravada, pronta para guardar
     * @throws PhotoRejectedException se a foto não passar em alguma conferência
     */
    public SanitizedPhoto sanitize(byte[] content) {
        if (content.length > MAX_BYTES) {
            throw new PhotoRejectedException(PhotoRejectedException.Reason.TOO_LARGE,
                    "Foto com " + content.length + " bytes, acima do limite");
        }
        PhotoFormat format = PhotoFormat.detect(content).orElseThrow(() -> new PhotoRejectedException(
                PhotoRejectedException.Reason.INVALID, "Assinatura de imagem não reconhecida"));
        BufferedImage image = decode(content, format);
        return new SanitizedPhoto(format, image.getWidth(), image.getHeight(), encode(image, format));
    }

    private static BufferedImage decode(byte[] content, PhotoFormat format) {
        ImageReader reader = ImageIO.getImageReadersByFormatName(format.imageIoName()).next();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            // ignoreMetadata = true: os metadados nem são interpretados.
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
                throw invalid("Dimensões fora do limite: " + width + "x" + height, null);
            }
            List<String> warnings = new ArrayList<>();
            reader.addIIOReadWarningListener((source, warning) -> warnings.add(warning));
            BufferedImage image = reader.read(0);
            if (!warnings.isEmpty()) {
                throw invalid("Imagem com defeito: " + warnings.getFirst(), null);
            }
            return image;
        } catch (PhotoRejectedException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Arquivo truncado, corrompido ou num modo que o JDK não lê (por exemplo, JPEG CMYK).
            throw invalid("Falha ao decodificar a imagem", e);
        } finally {
            reader.dispose();
        }
    }

    private static byte[] encode(BufferedImage image, PhotoFormat format) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format.imageIoName());
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (format == PhotoFormat.JPEG) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            // Sem metadados: só os pixels decodificados vão para o arquivo novo.
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao regravar a foto", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static PhotoRejectedException invalid(String detail, Throwable cause) {
        return new PhotoRejectedException(PhotoRejectedException.Reason.INVALID, detail, cause);
    }
}
