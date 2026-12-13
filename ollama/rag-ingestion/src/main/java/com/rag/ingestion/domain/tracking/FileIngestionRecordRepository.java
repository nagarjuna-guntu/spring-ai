package com.rag.ingestion.domain.tracking;

import com.rag.ingestion.domain.common.IngestionDomain;
import com.rag.ingestion.domain.common.IngestionStatus;
import com.rag.ingestion.domain.file.FileMetadata;

import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface FileIngestionRecordRepository
        extends ListCrudRepository<FileIngestionRecord, Long> {

    Optional<FileIngestionRecord> findByIngestionDomainAndRelativePath(
            IngestionDomain ingestionDomain, String relativePath);

    boolean existsByIngestionDomainAndRelativePathAndLastModifiedAtAndFileSizeBytesAndStatus(
            IngestionDomain ingestionDomain,
            String relativePath,
            Instant lastModifiedAt,
            long fileSizeBytes,
            IngestionStatus status);

    default boolean existsUnchangedWithStatus(FileMetadata metadata, IngestionStatus status) {
        return existsByIngestionDomainAndRelativePathAndLastModifiedAtAndFileSizeBytesAndStatus(
                metadata.domain(),
                metadata.relativePath(),
                metadata.lastModifiedTime(),
                metadata.fileSize(),
                status);
    }

    List<FileIngestionRecord> findAllByIngestionDomain(IngestionDomain ingestionDomain);

    List<FileIngestionRecord> findAllByIngestionDomainAndStatus(
            IngestionDomain ingestionDomain, IngestionStatus status);

    @Modifying
    @Query(
            """
            UPDATE file_ingestion_record
                SET status = 'FAILED',
                    last_error = :errorMessage,
                    updated_at = CURRENT_TIMESTAMP,
                    version = version + 1
                WHERE last_ingestion_request_id = :lastIngestionRequestId
                  AND status = 'PROCESSING'
            """)
    int markProcessingFilesAsFailedByRequestId(
            @Param("lastIngestionRequestId") String lastIngestionRequestId,
            @Param("errorMessage") String errorMessage);
}
