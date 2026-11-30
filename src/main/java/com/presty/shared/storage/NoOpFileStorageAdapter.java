package com.presty.shared.storage;

import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Default MVP adapter that avoids external S3/R2 dependencies while keeping storage contracts intact.
 */
@Component
public class NoOpFileStorageAdapter implements FileStoragePort {

    @Override
    public String store(String namespace, String originalFilename, InputStream content, String contentType) {
        Objects.requireNonNull(namespace, "Namespace must not be null");
        String sanitizedName = originalFilename == null || originalFilename.isBlank()
                ? "file"
                : originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_");
        return namespace + "/" + UUID.randomUUID() + "-" + sanitizedName;
    }

    @Override
    public Optional<String> resolveUrl(String fileKey) {
        if (fileKey == null || fileKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(fileKey);
    }

    @Override
    public void delete(String fileKey) {
        // No-op in MVP adapter
    }
}
