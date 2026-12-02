package com.rag.ingestion.domain.file;

import java.time.Instant;

public record FileFingerprint(String relativePath, Instant lastModifiedTime, long fileSize) {

    public static FileFingerprint of(String relativePath, Instant lastModifiedTime, long fileSize) {
        return new FileFingerprint(relativePath, lastModifiedTime, fileSize);
    }

    public static FileFingerprint from(FileMetadata metadata) {
        return new FileFingerprint(
                metadata.relativePath(), metadata.lastModifiedTime(), metadata.fileSize());
    }
}
