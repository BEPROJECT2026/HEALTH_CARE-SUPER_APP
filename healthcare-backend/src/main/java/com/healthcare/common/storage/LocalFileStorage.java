package com.healthcare.common.storage;

import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.exception.ServiceUnavailableException;
import com.healthcare.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;

/** Filesystem adapter for local development and single-node deployments. */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.storage", name = "provider", havingValue = "local", matchIfMissing = true)
public class LocalFileStorage implements FileStorage {

    private static final Pattern KEY = Pattern.compile("^[0-9a-f]{2}/[0-9a-f-]{36}$");

    private final Path root;

    public LocalFileStorage(AppProperties properties) {
        this.root = Path.of(properties.getStorage().getLocalPath()).toAbsolutePath().normalize();
    }

    @Override
    public String put(byte[] content, String contentType) {
        String id = UUID.randomUUID().toString();
        String key = id.substring(0, 2) + "/" + id;
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Path temp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
            Files.write(temp, content);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target);
            }
            return key;
        } catch (IOException e) {
            log.error("Private file storage write failed ({})", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("STORAGE_UNAVAILABLE", "The document could not be stored. Try again later");
        }
    }

    @Override
    public InputStream open(String key) {
        try {
            return Files.newInputStream(resolve(key));
        } catch (NoSuchFileException e) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "The stored document is unavailable");
        } catch (IOException e) {
            log.error("Private file storage read failed ({})", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("STORAGE_UNAVAILABLE", "The document could not be read. Try again later");
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            log.warn("Private file storage delete failed ({})", e.getClass().getSimpleName());
        }
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "The stored document is unavailable");
        }
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "The stored document is unavailable");
        }
        return path;
    }
}
