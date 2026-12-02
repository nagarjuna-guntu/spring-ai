package com.rag.ingestion.batch.common;

import com.rag.ingestion.domain.file.FileIngestionResult;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.document.Document;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.util.Assert;

import java.util.Objects;
import java.util.Optional;

@NullMarked
@Slf4j
public class DocumentDecisionFilterItemProcessor
        implements ItemProcessor<FileIngestionResult, FileIngestionResult> {

    private final DecisionModel decisionModel;
    private final DocumentDecisionPolicy decisionPolicy;
    private final DocumentMapper documentMapper;
    private final Timer evaluationTimer;
    private final Counter retainedChunksCounter;
    private final Counter droppedChunksCounter;

    public DocumentDecisionFilterItemProcessor(
            DecisionModel decisionModel,
            DocumentDecisionPolicy decisionPolicy,
            DocumentMapper documentMapper,
            String domainTag,
            MeterRegistry meterRegistry) {
        this.decisionModel =
                Objects.requireNonNull(decisionModel, "decisionModel must not be null");
        this.decisionPolicy =
                Objects.requireNonNull(decisionPolicy, "documentDecisionPolicy must not be null");
        this.documentMapper =
                Objects.requireNonNull(documentMapper, "documentMapper must not be null");

        Objects.requireNonNull(domainTag, "domainTag must not be null");
        Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");

        this.evaluationTimer =
                Timer.builder("rag.ingestion.chunk.decision.duration")
                        .description("Time spent evaluating chunk decision via DecisionModel")
                        .tag("domain", domainTag)
                        .register(meterRegistry);
        this.retainedChunksCounter =
                Counter.builder("rag.ingestion.chunk.decision.retained")
                        .description("Number of chunks retained after decision filtering")
                        .tag("domain", domainTag)
                        .register(meterRegistry);
        this.droppedChunksCounter =
                Counter.builder("rag.ingestion.chunk.decision.dropped")
                        .description("Number of chunks dropped during decision filtering")
                        .tag("domain", domainTag)
                        .register(meterRegistry);
    }

    @Override
    public @Nullable FileIngestionResult process(FileIngestionResult item) {
        Assert.notNull(item, "FileIngestionResult must not be null.");
        if (!decisionPolicy.enabled()) {
            return item;
        }
        var retainedDocs =
                item.documents().stream()
                        .map(this::evaluateDocument)
                        .flatMap(Optional::stream)
                        .toList();

        recordMetricsAndLog(item, item.documentCount(), retainedDocs.size());

        return retainedDocs.isEmpty()
                ? null
                : FileIngestionResult.of(item.metadata(), retainedDocs);
    }

    private Optional<Document> evaluateDocument(Document originalDocument) {
        return switch (originalDocument.getText()) {
            case null -> Optional.empty();
            case String text when text.isBlank() -> Optional.empty();
            case String text -> askDecision(originalDocument, text);
        };
    }

    private Optional<Document> askDecision(Document originalDoc, String text) {
        DecisionResponse decisionResponse =
                evaluationTimer.record(() -> decisionModel.call(text, decisionPolicy.questions()));

        DocumentDecisionOutcome decisionOutcome =
                DocumentDecisionOutcome.evaluate(decisionResponse, decisionPolicy);

        if (decisionOutcome.isAccepted()) {
            var enrichedDocument =
                    documentMapper.enrichWithDecisionOutcomeMetaData(originalDoc, decisionOutcome);

            return Optional.of(enrichedDocument);
        }

        log.atDebug()
                .addKeyValue("yesNoProbability", decisionOutcome.yesNo().probability())
                .addKeyValue("refusalReason", decisionOutcome.refusalReason())
                .log("Dropped document chunk during decision evaluation.");

        return Optional.empty();
    }

    private void recordMetricsAndLog(
            FileIngestionResult item, int totalDocCount, int retainedDocCount) {
        int droppedDocCount = totalDocCount - retainedDocCount;
        if (retainedDocCount > 0) {
            retainedChunksCounter.increment(retainedDocCount);
        }
        if (droppedDocCount > 0) {
            droppedChunksCounter.increment(droppedDocCount);
            log.atInfo()
                    .addKeyValue("relativePath", item.metadata().relativePath())
                    .addKeyValue("originalChunks", totalDocCount)
                    .addKeyValue("retainedChunks", retainedDocCount)
                    .addKeyValue("droppedChunks", droppedDocCount)
                    .log("Filtered low-signal chunks prior to vector and Lucene indexing.");
        }
        if (retainedDocCount == 0) {
            log.atWarn()
                    .addKeyValue("relativePath", item.metadata().relativePath())
                    .log("All chunks dropped by quality filter; skipping file indexing.");
        }
    }
}
