package com.rag.ingestion.batch.common;

import com.rag.ingestion.domain.file.FileIngestionResult;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Objects;

@NullMarked
@Slf4j
public class DocumentDecisionFilterItemProcessor
        implements ItemProcessor<FileIngestionResult, FileIngestionResult> {

    private final DocumentDecisionPolicy decisionPolicy;
    private final ChunkDecisionEvaluator chunkDecisionEvaluator;
    private final Counter retainedChunksCounter;
    private final Counter droppedChunksCounter;

    public DocumentDecisionFilterItemProcessor(
            DocumentDecisionPolicy decisionPolicy,
            ChunkDecisionEvaluator chunkDecisionEvaluator,
            String domainTag,
            MeterRegistry meterRegistry) {

        this.decisionPolicy =
                Objects.requireNonNull(decisionPolicy, "documentDecisionPolicy must not be null");
        this.chunkDecisionEvaluator =
                Objects.requireNonNull(
                        chunkDecisionEvaluator, "chunkDecisionEvaluator must not be null");
        Objects.requireNonNull(domainTag, "domainTag must not be null");
        Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");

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
        List<Document> retainedDocs =
                chunkDecisionEvaluator.decide(item.documents(), decisionPolicy);

        recordMetricsAndLog(item, item.documentCount(), retainedDocs.size());

        return retainedDocs.isEmpty()
                ? null
                : FileIngestionResult.of(item.metadata(), retainedDocs);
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
