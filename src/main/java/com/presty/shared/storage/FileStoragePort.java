package com.presty.shared.storage;

import java.io.InputStream;
import java.util.Optional;

/**
 * Storage port prepared for KYC documents and payment receipts.
 * MVP uses {@link NoOpFileStorageAdapter}; Phase 2 can swap in an S3/R2 adapter without touching domain modules.
 */
public interface FileStoragePort {

    String store(String namespace, String originalFilename, InputStream content, String contentType);

    Optional<String> resolveUrl(String fileKey);

    void delete(String fileKey);
}
