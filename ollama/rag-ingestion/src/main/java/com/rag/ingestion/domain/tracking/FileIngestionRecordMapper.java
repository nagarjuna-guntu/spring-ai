package com.rag.ingestion.domain.tracking;

import com.rag.ingestion.domain.common.IngestionStatus;
import com.rag.ingestion.domain.file.FileMetadata;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.time.Instant;
import java.util.Objects;

@Component
@NullMarked
public class FileIngestionRecordMapper {

    public FileIngestionRecord toProcessingEntity(
            FileMetadata metadata,
            @Nullable FileIngestionRecord existing,
            String lastIngestionRequestId) {

        Assert.hasText(lastIngestionRequestId, "Ingestion Request ID must not be blank.");

        return baseBuilder(metadata, existing, IngestionStatus.PROCESSING)
                .lastIngestionRequestId(lastIngestionRequestId)
                .ingestionRunCount(resolveIngestionRunCount(existing, lastIngestionRequestId))
                .lastError(null)
                .build();
    }

    public FileIngestionRecord toCompletedEntity(
            FileMetadata metadata,
            @Nullable FileIngestionRecord existing,
            int indexedDocumentCount) {

        Assert.isTrue(indexedDocumentCount >= 0, "Document count must not be negative");

        return baseBuilder(metadata, existing, IngestionStatus.COMPLETED)
                .indexedDocumentCount(indexedDocumentCount)
                .lastCompletedAt(Instant.now())
                .lastError(null)
                .build();
    }

    public FileIngestionRecord toFailedEntity(
            FileMetadata metadata,
            @Nullable FileIngestionRecord existing,
            @Nullable String errorMessage) {

        return baseBuilder(metadata, existing, IngestionStatus.FAILED)
                .lastError(errorMessage)
                .build();
    }

    private int resolveIngestionRunCount(
            @Nullable FileIngestionRecord existing, String lastIngestionRequestId) {
        return switch (existing) {
            case null -> 1;
            case FileIngestionRecord record
                    when Objects.equals(record.lastIngestionRequestId(), lastIngestionRequestId) ->
                    record.ingestionRunCount();
            case FileIngestionRecord record -> record.ingestionRunCount() + 1;
        };
    }

    private FileIngestionRecord.FileIngestionRecordBuilder baseBuilder(
            FileMetadata metadata,
            @Nullable FileIngestionRecord existing,
            IngestionStatus status) {

        Assert.notNull(metadata, "FileMetadata must not be null.");
        Assert.notNull(status, "Ingestion status must not be null.");

        var builder =
                existing == null ? FileIngestionRecord.builder().version(0) : existing.toBuilder();

        return builder.ingestionDomain(metadata.domain())
                .relativePath(metadata.relativePath())
                .lastModifiedAt(metadata.lastModifiedTime())
                .fileSizeBytes(metadata.fileSize())
                .status(status);
    }
}
