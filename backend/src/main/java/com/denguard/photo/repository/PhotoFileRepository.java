package com.denguard.photo.repository;

import com.denguard.config.DenguardProperties;
import com.denguard.photo.domain.SanitizedPhoto;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * Acesso às fotos em disco, na pasta {@code denguard.storage.dir}. Não é Spring Data: o banco guarda só a chave.
 *
 * <p>A chave é {@code <UUID aleatório>.jpg|png}; nada do cliente entra no nome. Leitura e remoção só aceitam
 * chaves nesse formato, o que impede sair da pasta (por exemplo, com {@code ../}).
 */
@Repository
public class PhotoFileRepository {

    private static final Pattern KEY = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)$");

    private static final String PROPERTY = "denguard.storage.dir";

    /** Escrita do conteúdo num arquivo; separada para os testes simularem falha de disco. */
    @FunctionalInterface
    interface ContentWriter {
        void write(Path path, byte[] content) throws IOException;
    }

    private final Path dir;
    private final ContentWriter writer;

    @Autowired
    public PhotoFileRepository(DenguardProperties properties) {
        this(Path.of(properties.storage().dir()));
    }

    /** Pasta informada diretamente (testes e uso fora do Spring). */
    public PhotoFileRepository(Path dir) {
        this(dir, Files::write);
    }

    PhotoFileRepository(Path dir, ContentWriter writer) {
        this.dir = prepare(dir.toAbsolutePath().normalize());
        this.writer = writer;
    }

    /**
     * Grava a foto com chave aleatória: escreve num temporário da mesma pasta e move para o nome final.
     *
     * @return a chave da foto
     * @throws UncheckedIOException se a gravação falhar; nenhum arquivo fica para trás
     */
    public String save(SanitizedPhoto photo) {
        String key = UUID.randomUUID() + "." + photo.format().extension();
        Path temp = null;
        try {
            temp = Files.createTempFile(dir, "upload-", ".tmp");
            writer.write(temp, photo.content());
            Files.move(temp, dir.resolve(key), StandardCopyOption.ATOMIC_MOVE);
            return key;
        } catch (IOException e) {
            deleteQuietly(temp);
            throw new UncheckedIOException("Falha ao gravar a foto", e);
        }
    }

    /** Conteúdo da foto, ou vazio se a chave não existir. */
    public Optional<byte[]> load(String key) {
        Path file = resolve(key);
        try {
            return Optional.of(Files.readAllBytes(file));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao ler a foto", e);
        }
    }

    /** Apaga a foto; chave inexistente não é erro. */
    public void delete(String key) {
        Path file = resolve(key);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao apagar a foto", e);
        }
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Chave de foto inválida");
        }
        return dir.resolve(key);
    }

    /** Cria a pasta se preciso e confere que dá para escrever nela; senão, a aplicação não sobe. */
    private static Path prepare(Path dir) {
        try {
            Files.createDirectories(dir);
            Path probe = Files.createTempFile(dir, "probe-", ".tmp");
            Files.delete(probe);
            return dir;
        } catch (AccessDeniedException e) {
            throw new IllegalStateException("Sem permissão de escrita na pasta de fotos (" + PROPERTY + "): " + dir, e);
        } catch (IOException e) {
            throw new IllegalStateException("Pasta de fotos inválida (" + PROPERTY + "): " + dir, e);
        }
    }

    private static void deleteQuietly(Path temp) {
        if (temp == null) {
            return;
        }
        try {
            Files.deleteIfExists(temp);
        } catch (IOException ignored) {
            // A falha original é a que importa; o temporário tem nome próprio e não conflita com fotos.
        }
    }
}
