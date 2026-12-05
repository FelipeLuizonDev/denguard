package com.denguard.photo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.denguard.photo.domain.PhotoFormat;
import com.denguard.photo.domain.SanitizedPhoto;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Gravação, leitura e remoção das fotos em disco (T1.05), numa pasta temporária, sem Spring.
 */
class PhotoFileRepositoryTest {

    private static final String KEY_PATTERN = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)$";

    @TempDir
    private Path dir;

    private static SanitizedPhoto photo(PhotoFormat format, int... values) {
        byte[] content = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            content[i] = (byte) values[i];
        }
        return new SanitizedPhoto(format, 1, 1, content);
    }

    @Test
    void scn_rnf11_10_saveUsesRandomKeyInConfiguredFolder() throws IOException {
        PhotoFileRepository repository = new PhotoFileRepository(dir);

        String first = repository.save(photo(PhotoFormat.PNG, 1, 2, 3));
        String second = repository.save(photo(PhotoFormat.PNG, 1, 2, 3));
        String jpeg = repository.save(photo(PhotoFormat.JPEG, 9));

        assertThat(first).matches(KEY_PATTERN).endsWith(".png").hasSizeLessThanOrEqualTo(100);
        assertThat(jpeg).matches(KEY_PATTERN).endsWith(".jpg");
        assertThat(second).isNotEqualTo(first);
        assertThat(Files.readAllBytes(dir.resolve(first))).containsExactly(1, 2, 3);
        assertThat(files()).containsExactlyInAnyOrder(first, second, jpeg);
    }

    @Test
    void scn_rnf11_11_loadAndDeleteByKey() {
        PhotoFileRepository repository = new PhotoFileRepository(dir);
        String key = repository.save(photo(PhotoFormat.JPEG, 7, 8));

        assertThat(repository.load(key)).hasValueSatisfying(content -> assertThat(content).containsExactly(7, 8));

        repository.delete(key);
        assertThat(repository.load(key)).isEmpty();
        repository.delete(key);
        assertThat(files()).isEmpty();
    }

    @Test
    void scn_rnf11_11_malformedKeysAreRejectedBeforeTouchingDisk() throws IOException {
        PhotoFileRepository repository = new PhotoFileRepository(dir.resolve("photos"));
        Files.writeString(dir.resolve("secret.jpg"), "não deve ser lido nem apagado");

        for (String key : new String[] {"../secret.jpg", "a/b.png", "", "123e4567-e89b-12d3-a456-426614174000.gif",
                "123E4567-E89B-12D3-A456-426614174000.png", "..\\secret.jpg", "123e4567-e89b-12d3-a456-426614174000.png/.."}) {
            assertThatThrownBy(() -> repository.load(key)).as(key).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> repository.delete(key)).as(key).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(dir.resolve("secret.jpg")).exists();
    }

    @Test
    void scn_rnf11_12_missingFolderIsCreatedAtStartup() {
        Path nested = dir.resolve("a").resolve("b");

        new PhotoFileRepository(nested);

        assertThat(nested).isDirectory();
    }

    @Test
    void scn_rnf11_12_fileInPlaceOfFolderPreventsStartup() throws IOException {
        Path file = Files.writeString(dir.resolve("uploads"), "não é pasta");

        assertThatThrownBy(() -> new PhotoFileRepository(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("denguard.storage.dir");
    }

    @Test
    void scn_rnf11_12_readOnlyFolderPreventsStartup() throws IOException {
        assumeThat(FileSystems.getDefault().supportedFileAttributeViews()).contains("posix");
        Path readOnly = Files.createDirectory(dir.resolve("read-only"));
        Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assumeThat(Files.isWritable(readOnly)).as("executando como root").isFalse();
            assertThatThrownBy(() -> new PhotoFileRepository(readOnly))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("denguard.storage.dir");
        } finally {
            Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void scn_rnf11_13_writeFailureLeavesNoFileBehind() {
        PhotoFileRepository repository = new PhotoFileRepository(dir, (path, content) -> {
            Files.write(path, new byte[] {1});
            throw new IOException("disco cheio (simulado)");
        });

        assertThatThrownBy(() -> repository.save(photo(PhotoFormat.PNG, 1, 2, 3)))
                .isInstanceOf(UncheckedIOException.class);
        assertThat(files()).isEmpty();
    }

    private List<String> files() {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.map(path -> path.getFileName().toString()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
