package com.example.documentloader;

import lombok.extern.slf4j.Slf4j;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.messaging.Message;
import org.springframework.util.Assert;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.io.File;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;

@Configuration
@Slf4j
public class ETLPipelineConfig {

    private final GameTitleLLMService gameTitleLLMService;
    private final FileUtilService fileUtilService;
    private final FileMover fileMover;
    private final ETLPipelineProperties etlPipelineProperties;

    public ETLPipelineConfig(
            GameTitleLLMService gameTitleLLMService,
            FileUtilService fileUtilService,
            FileMover fileMover,
            ETLPipelineProperties etlPipelineProperties) {
        this.gameTitleLLMService = gameTitleLLMService;
        this.fileUtilService = fileUtilService;
        this.fileMover = fileMover;
        this.etlPipelineProperties = etlPipelineProperties;
    }

    @Bean("vectorStoreScheduler")
    Scheduler vectorStoreScheduler() {
        return Schedulers.newBoundedElastic(
                etlPipelineProperties
                        .vectorStoreProps()
                        .batchConcurrency(), // Maximum number of concurrent threads for vector
                // store persistence
                100, // queue size for tasks waiting to be executed
                "vector-store");
    }

    // -------------------------------------------------------------------------
    // 1. Pipeline Stage Beans (in execution order)
    // -------------------------------------------------------------------------

    @Bean
    Function<Flux<Message<byte[]>>, Flux<Document>> documentReader() {
        return messageFlux -> messageFlux.flatMap(this::readMessage);
    }

    @Bean
    Function<Flux<Document>, Flux<List<Document>>> documentSplitter() {
        TokenTextSplitter splitter = buildTokenTextSplitter();
        return documentFlux ->
                documentFlux.flatMap(document -> splitSingleDocument(document, splitter), 1);
    }

    @Bean
    Function<Flux<List<Document>>, Flux<List<Document>>> chunkDecisionFilter(
            DecisionChunkFilterTransformer decisionFilter,
            ChunkDecisionProperties decisionProperties) {
        return listFlux ->
                listFlux.filter(documents -> !documents.isEmpty())
                        .flatMap(
                                documents ->
                                        filterDocumentChunks(
                                                documents, decisionFilter, decisionProperties),
                                1);
    }

    @Bean
    Function<Flux<List<Document>>, Flux<List<Document>>> titleDeterminer() {
        return listFlux ->
                listFlux.onBackpressureBuffer(etlPipelineProperties.backpressureBufferSize())
                        .filter(documents -> !documents.isEmpty())
                        .flatMap(this::enrichChunksWithGameTitle);
    }

    @Bean
    Function<Flux<List<Document>>, Mono<Void>> documentConsumer(
            VectorStore vectorStore,
            @Qualifier("vectorStoreScheduler") Scheduler vectorStoreScheduler) {
        return listFlux ->
                listFlux.filter(documents -> !documents.isEmpty())
                        .concatMap(documents ->
                                persistDocumentBatches(
                                        documents, vectorStore, vectorStoreScheduler))
                        .then();
    }

    // -------------------------------------------------------------------------
    // 2. Stage Execution Helpers
    // -------------------------------------------------------------------------

    private Mono<Document> readMessage(Message<byte[]> message) {
        return Mono.defer(() -> {
            File file = fileUtilService.getFile(message);
            String path = file.getAbsolutePath();
            return Mono.fromCallable(() -> extractDocumentWithTika(message, file, path))
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(Duration.ofSeconds(etlPipelineProperties.timeoutSeconds()))
                    .onErrorResume(ex -> {
                        routeFileToDlq("Document read", path, ex);
                        return Mono.empty();
                    });
        });
    }

    private Document extractDocumentWithTika(Message<byte[]> message, File file, String path) {
        log.info("Reading file [{}]", path);
        var documents = new TikaDocumentReader(new ByteArrayResource(message.getPayload())).get();

        Assert.state(
                !documents.isEmpty(),
                () ->
                        "Extracted document contains no structured data chunks for file [%s]"
                                .formatted(path));
        var document = documents.getFirst();
        Assert.state(
                document.getText() != null && !document.getText().isBlank(),
                () -> "Extracted document contains no text for file [%s].".formatted(path));
        document.getMetadata().put("file_originalFile_path", path);
        if (fileUtilService.isPremiumDocument(file)) {
            log.info("[{}] Document is identified as PREMIUM.", path);
            document.getMetadata().put("documentType", "PREMIUM");
        }
        return document;
    }

    private TokenTextSplitter buildTokenTextSplitter() {
        var splitterProps = etlPipelineProperties.tokenSplitterProps();
        return TokenTextSplitter.builder()
                .withChunkSize(splitterProps.chunkSize())
                .withMinChunkSizeChars(splitterProps.minChunkSizeChars())
                .withKeepSeparator(true)
                .build();
    }

    private Mono<List<Document>> splitSingleDocument(
            Document document, TokenTextSplitter splitter) {
        String path = fileUtilService.findFilePath(List.of(document));
        var timeout = etlPipelineProperties.tokenSplitterProps().timeoutSeconds();
        return Mono.fromCallable(() -> executeDocumentSplit(document, splitter, path))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(
                        Duration.ofSeconds(timeout),
                        Mono.error(
                                new TimeoutException(
                                        "Document splitting timed out for file [%s]"
                                                .formatted(path))))
                .onErrorResume(ex -> failStageToEmptyList("Document splitting", path, ex));
    }

    private List<Document> executeDocumentSplit(
            Document document, TokenTextSplitter splitter, String path) {
        log.info("Document splitting START - File [{}]", path);
        var chunks = splitter.apply(List.of(document));
        log.info(
                "Document splitting COMPLETED - File [{}] with chunks size : [{}].",
                path,
                chunks.size());
        return chunks;
    }

    private Mono<List<Document>> filterDocumentChunks(
            List<Document> documents,
            DecisionChunkFilterTransformer decisionFilter,
            ChunkDecisionProperties decisionProperties) {
        if (!decisionProperties.enabled()) {
            return Mono.just(documents);
        }

        String path = fileUtilService.findFilePath(documents);
        Duration scaledTimeout =
                Duration.ofSeconds(
                        decisionProperties.timeoutSeconds() * Math.max(1, documents.size()));

        return Mono.fromCallable(() -> decisionFilter.apply(documents))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(scaledTimeout)
                .doOnNext(retainedDocs -> handleAllChunksDropped(path, retainedDocs))
                .onErrorResume(ex -> failStageToEmptyList("Chunk decision filter", path, ex));
    }

    private void handleAllChunksDropped(String path, List<Document> retainedDocs) {
        if (retainedDocs.isEmpty()) {
            log.atWarn()
                    .addKeyValue("filePath", path)
                    .log(
                            "All chunks dropped by quality filter; rolling back and moving file to DLQ.");
            fileUtilService.rollbackFileAcceptance(path);
            fileMover.moveToDLQ(path);
        }
    }

    private Mono<List<Document>> enrichChunksWithGameTitle(List<Document> documents) {
        String path = fileUtilService.findFilePath(documents);
        Duration timeout =
                Duration.ofSeconds(etlPipelineProperties.titleDeterminerProps().timeoutSeconds());

        return Mono.fromCallable(() -> determineAndTagGameTitle(documents, path))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(timeout)
                .onErrorResume(ex -> failStageToEmptyList("Title determination", path, ex));
    }

    private List<Document> determineAndTagGameTitle(List<Document> documents, String path) {
        String sampleText = extractTitleSampleText(documents, path);
        GameTitle gameTitle = resolveValidGameTitle(sampleText, path);

        documents.forEach(
                document -> document.getMetadata().put("gameTitle", gameTitle.normalizedTitle()));

        log.info(
                "Title determination COMPLETED. File - [{}] title=[{}]",
                path,
                gameTitle.normalizedTitle());
        return documents;
    }

    private String extractTitleSampleText(List<Document> documents, String path) {
        var titleContextLimit = etlPipelineProperties.titleDeterminerProps().chunkLimit();
        String combinedText =
                documents.stream()
                        .limit(titleContextLimit)
                        .map(Document::getText)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(System.lineSeparator()));

        Assert.state(
                !combinedText.isBlank(),
                () ->
                        "Document context is empty for title determination for file [%s]."
                                .formatted(path));
        return combinedText;
    }

    private GameTitle resolveValidGameTitle(String sampleText, String path) {
        log.info("Calling LLM to determine the game title for file [{}].", path);
        GameTitle gameTitle = gameTitleLLMService.findGameTitle(sampleText);
        Assert.state(
                gameTitle != null && gameTitle.isValid(),
                () -> "LLM returned an invalid game title for file [%s].".formatted(path));
        return gameTitle;
    }

    private Mono<Void> persistDocumentBatches(
            List<Document> documents, VectorStore vectorStore, Scheduler vectorStoreScheduler) {
        String path = fileUtilService.findFilePath(documents);
        int totalChunks = documents.size();
        int batchSize = etlPipelineProperties.vectorStoreProps().batchSize();
        int batchConcurrency = etlPipelineProperties.vectorStoreProps().batchConcurrency();

        return Mono.defer(() -> {
            log.atDebug()
                    .addKeyValue("path", path)
                    .addKeyValue("totalChunks", totalChunks)
                    .addKeyValue("batchSize", batchSize)
                    .addKeyValue("batchConcurrency", batchConcurrency)
                    .log("Vector store persistence STARTED.");

            return Flux.fromIterable(documents)
                    .buffer(batchSize)
                    .index()
                    .flatMap(
                            indexedBatch ->
                                    writeSingleBatch(
                                            path,
                                            indexedBatch.getT1() + 1,
                                            indexedBatch.getT2(),
                                            vectorStore,
                                            vectorStoreScheduler),
                            batchConcurrency)
                    .then()
                    .doOnSuccess(_ -> {
                        log.atDebug()
                                .addKeyValue("path", path)
                                .addKeyValue("totalChunks", totalChunks)
                                .log("Vector store persistence COMPLETED.");
                        fileMover.moveProcessedFile(path);
                    })
                    .onErrorResume(ex -> {
                        routeFileToDlq("Vector store persistence", path, ex);
                        return Mono.empty();
                    });
        });
    }

    private Mono<Void> writeSingleBatch(
            String path,
            long batchNumber,
            List<Document> batch,
            VectorStore vectorStore,
            Scheduler vectorStoreScheduler) {
        return Mono.fromRunnable(
                        () -> {
                            log.atDebug()
                                    .addKeyValue("path", path)
                                    .addKeyValue("batchNumber", batchNumber)
                                    .addKeyValue("chunks", batch.size())
                                    .log("Vector store batch STARTED.");
                            vectorStore.accept(batch);
                            log.atDebug()
                                    .addKeyValue("path", path)
                                    .addKeyValue("batchNumber", batchNumber)
                                    .addKeyValue("chunks", batch.size())
                                    .log("Vector store batch COMPLETED.");
                        })
                .subscribeOn(vectorStoreScheduler)
                .then();
    }

    // -------------------------------------------------------------------------
    // 3. Unified DLQ & Error Handling Helpers
    // -------------------------------------------------------------------------

    private Mono<List<Document>> failStageToEmptyList(String stageName, String path, Throwable ex) {
        routeFileToDlq(stageName, path, ex);
        return Mono.just(List.of());
    }

    private void routeFileToDlq(String stageName, String path, Throwable ex) {
        logStageError(stageName, path, ex);
        fileUtilService.rollbackFileAcceptance(path);
        fileMover.moveToDLQ(path);
    }

    private void logStageError(String stageName, String path, Throwable ex) {
        switch (ex) {
            case TimeoutException timeoutEx ->
                    log.error(
                            "[{}] {} timed out. Re-routing file to DLQ: {}",
                            path,
                            stageName,
                            timeoutEx.getMessage(),
                            timeoutEx);
            case IllegalArgumentException illegalArgEx ->
                    log.error(
                            "[{}] {} failed due to invalid file reference. Re-routing file to DLQ: {}",
                            path,
                            stageName,
                            illegalArgEx.getMessage(),
                            illegalArgEx);
            case IllegalStateException illegalStateEx ->
                    log.error(
                            "[{}] {} failed due to invalid document state. Re-routing file to DLQ: {}",
                            path,
                            stageName,
                            illegalStateEx.getMessage(),
                            illegalStateEx);
            default ->
                    log.error(
                            "[{}] {} failed unexpectedly. Re-routing file to DLQ: {}",
                            path,
                            stageName,
                            ex.getMessage(),
                            ex);
        }
    }
}
