package com.rag.ingestion.batch.common;

import com.rag.ingestion.domain.file.FileIngestionResult;
import com.rag.ingestion.domain.file.FileMetadata;
import com.rag.ingestion.domain.tracking.IngestedFileLogTrackingManager;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.batch.core.listener.ItemProcessListener;
import org.springframework.batch.core.listener.ItemWriteListener;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.infrastructure.item.Chunk;

import java.util.function.Function;

@NullMarked
@Slf4j
public class IngestionTrackingListener<T>
        implements ItemProcessListener<T, FileIngestionResult>,
                ItemWriteListener<FileIngestionResult>,
                SkipListener<T, FileIngestionResult> {

    private final IngestedFileLogTrackingManager ingestedFileLogTrackingManager;
    private final Function<T, FileMetadata> metadataExtractor;
    private final String ingestionRequestId;

    public IngestionTrackingListener(
            IngestedFileLogTrackingManager ingestedFileLogTrackingManager,
            Function<T, FileMetadata> metadataExtractor,
            String ingestionRequestId) {
        this.ingestedFileLogTrackingManager = ingestedFileLogTrackingManager;
        this.metadataExtractor = metadataExtractor;
        this.ingestionRequestId = ingestionRequestId;
    }

    @Override
    public void beforeProcess(T item) {
        FileMetadata metadata = metadataExtractor.apply(item);
        ingestedFileLogTrackingManager.markProcessing(metadata, ingestionRequestId);

        log.atDebug()
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .addKeyValue("domain", metadata.domain())
                .addKeyValue("relativePath", metadata.relativePath())
                .log("Marked file as PROCESSING.");
    }

    public void afterProcess(T item, @Nullable FileIngestionResult result) {
        if (FileIngestionResult.isNullProcessorResult(result)) {
            FileMetadata metadata = metadataExtractor.apply(item);
            ingestedFileLogTrackingManager.markCompleted(metadata, 0);

            log.atInfo()
                    .addKeyValue("ingestionRequestId", ingestionRequestId)
                    .addKeyValue("domain", metadata.domain())
                    .addKeyValue("relativePath", metadata.relativePath())
                    .addKeyValue("status", "COMPLETED")
                    .addKeyValue("outcome", "NO_DOCUMENTS_WRITTEN")
                    .addKeyValue("documentCount", 0)
                    .log("File processing completed successfully; no documents were written.");
        }
    }

    @Override
    public void afterWrite(Chunk<? extends FileIngestionResult> chunk) {
        chunk.getItems()
                .forEach(item ->
                        ingestedFileLogTrackingManager.markCompleted(
                                item.metadata(), item.documentCount()));

        log.atDebug()
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .log("Marked file as COMPLETED.");
    }

    @Override
    public void onSkipInRead(Throwable throwable) {
        log.atWarn()
                .setCause(throwable)
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .log("Skipped item during read phase.");
    }

    @Override
    public void onSkipInProcess(T item, Throwable throwable) {
        FileMetadata metaData = metadataExtractor.apply(item);
        ingestedFileLogTrackingManager.markFailedIfProcessing(metaData, throwable);

        log.atWarn()
                .setCause(throwable)
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .addKeyValue("phase", "PROCESS")
                .addKeyValue("domain", metaData.domain())
                .addKeyValue("relativePath", metaData.relativePath())
                .log("Skipped file during process phase and marked as FAILED.");
    }

    @Override
    public void onSkipInWrite(FileIngestionResult fileIngestionResult, Throwable throwable) {

        ingestedFileLogTrackingManager.markFailedIfProcessing(
                fileIngestionResult.metadata(), throwable);

        log.atWarn()
                .setCause(throwable)
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .addKeyValue("phase", "WRITE")
                .addKeyValue("domain", fileIngestionResult.metadata().domain())
                .addKeyValue("relativePath", fileIngestionResult.metadata().relativePath())
                .log("Skipped file during write phase and marked as FAILED.");
    }
}
