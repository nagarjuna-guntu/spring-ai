package com.rag.ingestion.batch.gamedocs;

import com.rag.ingestion.domain.file.FileIngestionResult;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
@NullMarked
@Slf4j
public class BoardGameVectorStoreItemWriter implements ItemWriter<FileIngestionResult> {

    public static final String SOURCE_FILE_PATH = "sourceFilePath";

    private final VectorStore vectorStore;
    private final DistributionSummary documentCountSummary;

    public BoardGameVectorStoreItemWriter(
            @Qualifier("boardGameVectorStore") VectorStore vectorStore,
            MeterRegistry meterRegistry) {
        this.vectorStore = Objects.requireNonNull(vectorStore, "vectorStore can not be null");
        Objects.requireNonNull(meterRegistry, "meterRegistry must not be null.");

        this.documentCountSummary =
                DistributionSummary.builder("rag.ingestion.document.count")
                        .description(
                                "Number of document chunks submitted to the vector store per source file")
                        .tag("domain", "board-games")
                        .register(meterRegistry);
    }

    @Override
    public void write(Chunk<? extends FileIngestionResult> chunk) {
        chunk.forEach(this::replaceExistingDocuments);
    }

    private void replaceExistingDocuments(FileIngestionResult fileIngestionResult) {
        String sourceFilePath = fileIngestionResult.metadata().relativePath();
        List<Document> documents = fileIngestionResult.documents();
        deleteExistingDocuments(sourceFilePath);
        vectorStore.add(documents);
        documentCountSummary.record(documents.size());
        log.atInfo()
                .addKeyValue(SOURCE_FILE_PATH, sourceFilePath)
                .addKeyValue("docCount", documents.size())
                .log("Documents added successfully to the Vector store.");
    }

    private void deleteExistingDocuments(String sourceFilePath) {
        var filter = new FilterExpressionBuilder().eq(SOURCE_FILE_PATH, sourceFilePath).build();
        vectorStore.delete(filter);
        log.atInfo()
                .addKeyValue(SOURCE_FILE_PATH, sourceFilePath)
                .log("Existing file has been deleted successfully for re-vectorizing");
    }
}
