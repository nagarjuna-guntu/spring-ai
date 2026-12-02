package com.rag.ingestion.domain.file;

import com.rag.ingestion.domain.common.IngestionDomain;

import java.nio.file.Path;
import java.time.Instant;

public record FileMetadata(
        IngestionDomain domain,
        String relativePath,
        Instant lastModifiedTime,
        long fileSize,
        Path absolutePath) {

    public static FileMetadata of(
            IngestionDomain domain,
            String relativePath,
            Instant lastModifiedTime,
            long fileSize,
            Path absolutePath) {
        return new FileMetadata(domain, relativePath, lastModifiedTime, fileSize, absolutePath);
    }
}
