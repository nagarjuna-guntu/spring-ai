package com.rag.ingestion.batch.gamedocs;

import com.rag.ingestion.batch.common.DocumentMapper;
import com.rag.ingestion.domain.file.FileIngestionException;
import com.rag.ingestion.domain.file.FileIngestionResult;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
@NullMarked
@Slf4j
public class BoardGameDocumentItemProcessor
        implements ItemProcessor<BoardGameFile, FileIngestionResult> {

    private final TokenTextSplitter tokenTextSplitter;
    private final DocumentMapper documentMapper;
    private final Timer documentReadTimer;
    private final Timer documentSplitTimer;

    public BoardGameDocumentItemProcessor(
            TokenTextSplitter tokenTextSplitter,
            DocumentMapper documentMapper,
            MeterRegistry meterRegistry) {
        this.tokenTextSplitter =
                Objects.requireNonNull(tokenTextSplitter, "tokenTextSplitter must not be null.");
        this.documentMapper =
                Objects.requireNonNull(documentMapper, "documentMapper must not be null.");
        Objects.requireNonNull(meterRegistry, "meterRegistry must not be null.");

        this.documentReadTimer =
                Timer.builder("rag.ingestion.document.read")
                        .description("Time spent reading ingestion files")
                        .tag("domain", "board-games")
                        .register(meterRegistry);
        this.documentSplitTimer =
                Timer.builder("rag.ingestion.document.split")
                        .description("Time spent splitting ingestion files")
                        .tag("domain", "board-games")
                        .register(meterRegistry);
    }

    @Override
    public @Nullable FileIngestionResult process(BoardGameFile file) {
        // Implementation for processing the board game file and splitting it into documents
        String normalizedGameID = file.validateGameId(); // Validate and get the normalized game ID
        List<Document> chunks = readAndSplitDocuments(file);
        String sourceId = file.sourceId();
        var baseMetadata = file.toBaseMetadata();
        var enrichedChunks =
                documentMapper.mapChunksToIngestionDocuments(chunks, baseMetadata, sourceId);

        log.atInfo()
                .addKeyValue("relativePath", file.path().normalize())
                .addKeyValue("fileName", file.fileName())
                .addKeyValue("normalizedGameID", normalizedGameID)
                .addKeyValue("chunkCount", chunks.size())
                .addKeyValue("sourceId", sourceId)
                .addKeyValue("enrichedChunks", enrichedChunks.size())
                .log("File has been processed successfully.");

        return FileIngestionResult.of(file.metadata(), enrichedChunks);
    }

    private List<Document> readAndSplitDocuments(BoardGameFile file) {
        var resource = new FileSystemResource(file.path());
        var documentReader = new TikaDocumentReader(resource);
        List<Document> documents = documentReadTimer.record(documentReader::read);
        List<Document> chunks = documentSplitTimer.record(() -> tokenTextSplitter.split(documents));
        if (chunks.isEmpty()) {
            throw new FileIngestionException(
                    "No document chunks generated for file: " + file.metadata().relativePath());
        }

        return chunks;
    }
}
