package com.rag.ingestion.domain.tracking;

import com.rag.ingestion.domain.common.IngestionDomain;
import com.rag.ingestion.domain.common.IngestionStatus;
import com.rag.ingestion.domain.file.FileFingerprint;
import com.rag.ingestion.domain.file.FileMetadata;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@Transactional(readOnly = true)
public class FileIngestionTrackingQueryService {

    private final FileIngestionRecordRepository fileIngestionRecordRepository;

    public FileIngestionTrackingQueryService(
            FileIngestionRecordRepository fileIngestionRecordRepository) {
        this.fileIngestionRecordRepository = fileIngestionRecordRepository;
    }

    public Set<FileFingerprint> findCompletedFileFingerprints(IngestionDomain domain) {
        Assert.notNull(domain, "Ingestion domain must not be null");
        return fileIngestionRecordRepository
                .findAllByIngestionDomainAndStatus(domain, IngestionStatus.COMPLETED)
                .stream()
                .map(this::toFileFingerprint)
                .collect(Collectors.toSet());
    }

    private FileFingerprint toFileFingerprint(FileIngestionRecord record) {
        return FileFingerprint.of(
                record.relativePath(), record.lastModifiedAt(), record.fileSizeBytes());
    }

    public boolean isAlreadyIngested(FileMetadata metadata) {
        Assert.notNull(metadata, "File metadata must not be null");

        boolean alreadyIngested =
                fileIngestionRecordRepository.existsUnchangedWithStatus(
                        metadata, IngestionStatus.COMPLETED);
        log.atDebug()
                .addKeyValue("domain", metadata.domain())
                .addKeyValue("relativePath", metadata.relativePath())
                .addKeyValue("alreadyIngested", alreadyIngested)
                .log("Checked file ingestion status.");

        return alreadyIngested;
    }

    public boolean needsIngestion(FileMetadata metadata) {
        return !isAlreadyIngested(metadata);
    }
}
