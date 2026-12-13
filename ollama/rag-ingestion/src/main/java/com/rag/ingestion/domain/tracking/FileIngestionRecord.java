package com.rag.ingestion.domain.tracking;

import com.rag.ingestion.domain.common.IngestionDomain;
import com.rag.ingestion.domain.common.IngestionStatus;

import lombok.Builder;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;

@Table("file_ingestion_record")
@Builder(toBuilder = true)
public record FileIngestionRecord(
        @Id Long id,
        @Column("ingestion_domain") IngestionDomain ingestionDomain,
        @Column("relative_path") String relativePath,
        @Column("last_modified_at") Instant lastModifiedAt,
        @Column("file_size_bytes") long fileSizeBytes,
        @Column("status") IngestionStatus status,
        @Column("indexed_document_count") Integer indexedDocumentCount,
        @Column("ingestion_run_count") int ingestionRunCount,
        @Column("last_completed_at") Instant lastCompletedAt,
        @Column("last_error") String lastError,
        @CreatedDate @Column("created_at") Instant createdAt,
        @LastModifiedDate @Column("updated_at") Instant updatedAt,
        @Column("last_ingestion_request_id") String lastIngestionRequestId,
        @Version @Column("version") int version) {}
