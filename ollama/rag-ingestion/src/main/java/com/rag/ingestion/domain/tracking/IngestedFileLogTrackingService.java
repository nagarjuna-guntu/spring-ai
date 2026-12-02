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
public class IngestedFileLogTrackingService {

    private final IngestedFileLogRepository ingestedFileLogRepository;

    public IngestedFileLogTrackingService(IngestedFileLogRepository ingestedFileLogRepository) {
        this.ingestedFileLogRepository = ingestedFileLogRepository;
    }

    public Set<FileFingerprint> findCompletedFilesByFingerprints(IngestionDomain domain) {
        Assert.notNull(domain, "Ingestion domain must not be null");
        return ingestedFileLogRepository
                .findAllByIngestionDomainAndIngestionStatus(domain, IngestionStatus.COMPLETED)
                .stream()
                .map(this::toFileFingerprint)
                .collect(Collectors.toSet());
    }

    private FileFingerprint toFileFingerprint(IngestedFileLog fileLog) {
        return FileFingerprint.of(
                fileLog.filePath(), fileLog.lastModifiedTime(), fileLog.fileSize());
    }

    public boolean isAlreadyIngested(FileMetadata metadata) {
        Assert.notNull(metadata, "File metadata must not be null");

        boolean alreadyIngested =
                ingestedFileLogRepository.existsUnchangedWithStatus(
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
