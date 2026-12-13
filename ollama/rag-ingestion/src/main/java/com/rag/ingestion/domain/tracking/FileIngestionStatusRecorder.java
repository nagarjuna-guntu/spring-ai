package com.rag.ingestion.domain.tracking;

import com.rag.ingestion.domain.common.IngestionStatus;
import com.rag.ingestion.domain.file.FileMetadata;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.util.Objects;
import java.util.Optional;

@Service
@Slf4j
@NullMarked
public class FileIngestionStatusRecorder {

    private static final int MAX_ERROR_LENGTH = 2000;
    private final FileIngestionRecordRepository fileIngestionRecordRepository;
    private final FileIngestionRecordMapper fileIngestionRecordMapper;

    public FileIngestionStatusRecorder(
            FileIngestionRecordRepository fileIngestionRecordRepository,
            FileIngestionRecordMapper fileIngestionRecordMapper) {
        this.fileIngestionRecordRepository =
                Objects.requireNonNull(
                        fileIngestionRecordRepository,
                        "FileIngestionRecordRepository must not be null");
        this.fileIngestionRecordMapper =
                Objects.requireNonNull(
                        fileIngestionRecordMapper,
                        "FileIngestionRecordMapper must not be null");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markProcessing(FileMetadata metadata, String ingestionRequestId) {
        // Create or update tracking record as PROCESSING
        Assert.notNull(metadata, "File metadata cannot be null");
        Assert.notNull(ingestionRequestId, "Ingestion request ID cannot be null");

        FileIngestionRecord existing = findExistingRecord(metadata).orElse(null);
        FileIngestionRecord processingRecord =
                fileIngestionRecordMapper.toProcessingEntity(
                        metadata, existing, ingestionRequestId);
        fileIngestionRecordRepository.save(processingRecord);
    }

    @Transactional
    public void markCompleted(FileMetadata metadata, int indexedDocumentCount) {
        // Update tracking record as COMPLETED
        Assert.notNull(metadata, "File metadata cannot be null");
        Assert.isTrue(indexedDocumentCount >= 0, "Document count can not be negative.");

        FileIngestionRecord existing = findExistingRecord(metadata).orElse(null);
        FileIngestionRecord completedRecord =
                fileIngestionRecordMapper.toCompletedEntity(
                        metadata, existing, indexedDocumentCount);
        fileIngestionRecordRepository.save(completedRecord);

        log.atDebug()
                .addKeyValue("domain", completedRecord.ingestionDomain())
                .addKeyValue("relativePath", metadata.relativePath())
                .addKeyValue("indexedDocumentCount", completedRecord.indexedDocumentCount())
                .log("Marked chunk files as COMPLETED.");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int markProcessingFilesAsFailedByRequestId(
            String ingestionRequestId, Throwable throwable) {
        // Update tracking record as FAILED
        Assert.hasText(ingestionRequestId, "Ingestion Request ID can not be null");
        Assert.notNull(throwable, "Exception can not be null");

        String errorMessage = buildFailureSummary(throwable);
        int updatedCount =
                fileIngestionRecordRepository.markProcessingFilesAsFailedByRequestId(
                        ingestionRequestId, errorMessage);
        if (updatedCount > 0) {
            log.atWarn()
                    .addKeyValue("ingestionRequestId", ingestionRequestId)
                    .addKeyValue("updatedCount", updatedCount)
                    .addKeyValue("reason", errorMessage)
                    .log("Marked orphaned PROCESSING tracking records as FAILED.");
        } else {
            log.atDebug()
                    .addKeyValue("ingestionRequestId", ingestionRequestId)
                    .log("No PROCESSING tracking records found to mark as FAILED.");
        }
        return updatedCount;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailedIfStillProcessing(FileMetadata metadata, Throwable throwable) {
        Assert.notNull(metadata, "File metadata must not be null");
        Assert.notNull(throwable, "Throwable must not be null");

        String errorMessage = buildFailureSummary(throwable);
        switch (findExistingRecord(metadata).orElse(null)) {
            case FileIngestionRecord existingRecord
                    when existingRecord.status() == IngestionStatus.PROCESSING -> {
                var failedRecord =
                        fileIngestionRecordMapper.toFailedEntity(
                                metadata, existingRecord, errorMessage);
                fileIngestionRecordRepository.save(failedRecord);
            }
            case FileIngestionRecord record ->
                    log.atDebug()
                            .addKeyValue("domain", metadata.domain())
                            .addKeyValue("relativePath", metadata.relativePath())
                            .addKeyValue("currentStatus", record.status())
                            .log(
                                    "Ignored FAILED/COMPLETED transition because tracking record is not PROCESSING."); // Intentionally ignore if already COMPLETED, already FAILED.
            case null ->
                    log.atWarn()
                            .addKeyValue("domain", metadata.domain())
                            .addKeyValue("relativePath", metadata.relativePath())
                            .log("Ignored FAILED transition because no tracking record exists.");
        }
    }

    private Optional<FileIngestionRecord> findExistingRecord(FileMetadata metadata) {
        return fileIngestionRecordRepository.findByIngestionDomainAndRelativePath(
                metadata.domain(), metadata.relativePath());
    }

    private String buildFailureSummary(Throwable throwable) {
        String baseException = formatThrowableMessage(throwable);
        Throwable rootCause = NestedExceptionUtils.getRootCause(throwable);
        String errorSummary =
                (rootCause != null && rootCause != throwable)
                        ? String.join(
                                "| Caused by: ", baseException, formatThrowableMessage(rootCause))
                        : baseException;
        return errorSummary.length() > MAX_ERROR_LENGTH
                ? errorSummary.substring(0, MAX_ERROR_LENGTH)
                : errorSummary;
    }

    private String formatThrowableMessage(Throwable throwable) {
        String exceptionName = throwable.getClass().getName();
        String message = throwable.getMessage();
        return (message == null || message.isBlank())
                ? exceptionName
                : String.join(": ", exceptionName, message);
    }
}
