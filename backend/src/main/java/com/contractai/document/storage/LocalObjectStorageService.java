package com.contractai.document.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
@ConditionalOnProperty(name = "app.storage.type", havingValue = "local")
public class LocalObjectStorageService implements ObjectStorageService {

    private final Path rootDir;

    public LocalObjectStorageService(StorageProperties props) {
        this.rootDir = Path.of(props.localDir() != null ? props.localDir() : "./data/uploads").toAbsolutePath();
    }

    @Override
    public void putObject(String key, byte[] content, String contentType) {
        try {
            Path target = resolveSafe(key);
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store object locally: " + key, e);
        }
    }

    @Override
    public byte[] getObject(String key) {
        try {
            return Files.readAllBytes(resolveSafe(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read object locally: " + key, e);
        }
    }

    @Override
    public void deleteObject(String key) {
        try {
            Files.deleteIfExists(resolveSafe(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete object locally: " + key, e);
        }
    }

    private Path resolveSafe(String key) {
        Path resolved = rootDir.resolve(key).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new SecurityException("Invalid storage key path traversal attempt: " + key);
        }
        return resolved;
    }
}
