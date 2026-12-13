package com.rag.ingestion.batch.common;

import com.rag.ingestion.domain.file.FileIngestionResult;
import com.rag.ingestion.domain.file.FileMetadata;
import com.rag.ingestion.domain.tracking.FileIngestionStatusRecorder;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.batch.core.listener.ItemProcessListener;
import org.springframework.batch.core.listener.ItemWriteListener;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.util.Assert;

import java.util.Objects;
import java.util.function.Function;

@NullMarked
@Slf4j
public class FileIngestionTrackingListener<T>
        implements ItemProcessListener<T, FileIngestionResult>,
                ItemWriteListener<FileIngestionResult>,
                SkipListener<T, FileIngestionResult> {

    private final FileIngestionStatusRecorder fileIngestionStatusRecorder;
    private final Function<T, FileMetadata> metadataExtractor;
    private final String ingestionRequestId;

    public FileIngestionTrackingListener(
            FileIngestionStatusRecorder fileIngestionStatusRecorder,
            Function<T, FileMetadata> metadataExtractor,
            String ingestionRequestId) {
        this.fileIngestionStatusRecorder =
                Objects.requireNonNull(
                        fileIngestionStatusRecorder,
                        "fileIngestionStatusRecorder must not be null");
        this.metadataExtractor =
                Objects.requireNonNull(metadataExtractor, "metadataExtractor must not be null");
        Assert.hasText(ingestionRequestId, "ingestionRequestId must not be blank");
        this.ingestionRequestId = ingestionRequestId;
    }

    @Override
    public void beforeProcess(T item) {
        FileMetadata metadata = metadataExtractor.apply(item);
        fileIngestionStatusRecorder.markProcessing(metadata, ingestionRequestId);

        log.atDebug()
                .addKeyValue("ingestionRequestId", ingestionRequestId)
                .addKeyValue("domain", metadata.domain())
                .addKeyValue("relativePath", metadata.relativePath())
                .log("Marked file as PROCESSING.");
    }

    public void afterProcess(T item, @Nullable FileIngestionResult result) {
        if (FileIngestionResult.isNullProcessorResult(result)) {
            FileMetadata metadata = metadataExtractor.apply(item);
            fileIngestionStatusRecorder.markCompleted(metadata, 0);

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
                        fileIngestionStatusRecorder.markCompleted(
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
        fileIngestionStatusRecorder.markFailedIfStillProcessing(metaData, throwable);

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

        fileIngestionStatusRecorder.markFailedIfStillProcessing(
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
