package com.rag.ingestion.batch.common;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.document.Document;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;

@NullMarked
@Slf4j
public class ChunkDecisionEvaluator {
    private final DecisionModelClient decisionModelClient;
    private final DocumentMapper documentMapper;
    private final Timer decisionCallTimer;

    public ChunkDecisionEvaluator(
            DecisionModelClient decisionModelClient,
            DocumentMapper documentMapper,
            String domainTag,
            MeterRegistry meterRegistry) {
        this.decisionModelClient =
                Objects.requireNonNull(decisionModelClient, "decisionModelClient must not be null");
        this.documentMapper =
                Objects.requireNonNull(documentMapper, "documentMapper must not be null");
        Objects.requireNonNull(domainTag, "domainTag must not be null");
        Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");

        this.decisionCallTimer =
                Timer.builder("rag.ingestion.chunk.decision.duration")
                        .description("Time spent evaluating chunk decision via DecisionModel")
                        .tag("domain", domainTag)
                        .register(meterRegistry);
    }

    @SuppressWarnings("preview")
    public List<Document> decide(List<Document> originalDocuments, DocumentDecisionPolicy policy) {
        Objects.requireNonNull(originalDocuments, "documents must not be null");
        Objects.requireNonNull(policy, "policy must not be null");

        if (originalDocuments.isEmpty()) {
            return List.of();
        }

        if (originalDocuments.size() == 1) {
            ChunkDecision decision = decideChunk(originalDocuments.getFirst(), policy);
            return switch (decision) {
                case ChunkDecision.Accepted(var document) -> List.of(document);
                case ChunkDecision.Rejected _ -> List.of();
            };
        }

        try (var scope =
                StructuredTaskScope.open(
                        StructuredTaskScope.Joiner.<ChunkDecision>allSuccessfulOrThrow())) {
            originalDocuments.forEach(document -> scope.fork(() -> decideChunk(document, policy)));
            List<ChunkDecision> decisions = scope.join();
            return decisions.stream()
                    .<Document>mapMulti((decision, downstream) -> {
                        if (decision instanceof ChunkDecision.Accepted(var document)) {
                            downstream.accept(document);
                        }
                    })
                    .toList();
        } catch (ExecutionException executionException) {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(executionException);
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("Chunk decision evaluation failed.", cause);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while executing chunk decisions.", interruptedException);
        }
    }

    private ChunkDecision decideChunk(Document originalDocument, DocumentDecisionPolicy policy) {
        Assert.notNull(originalDocument, "Document cannot be null");
        return switch (originalDocument.getText()) {
            case null -> ChunkDecision.rejected(ChunkDecision.RejectionReason.BLANK_TEXT);
            case String text when text.isBlank() ->
                    ChunkDecision.rejected(ChunkDecision.RejectionReason.BLANK_TEXT);
            case String text -> askDecision(originalDocument, text, policy);
        };
    }

    private ChunkDecision askDecision(
            Document original, String text, DocumentDecisionPolicy policy) {

        DecisionResponse decisionResponse =
                decisionCallTimer.record(
                        () -> decisionModelClient.decide(text, policy.toQuestionMap()));

        DocumentDecisionOutcome decisionOutcome =
                DocumentDecisionOutcome.fromResponse(decisionResponse, policy);

        return switch (decisionOutcome) {
            case DocumentDecisionOutcome decision when decision.isAccepted() -> {
                var enrichedDocument =
                        documentMapper.withDecisionMetadata(original, decisionOutcome);
                yield ChunkDecision.accepted(enrichedDocument);
            }
            case DocumentDecisionOutcome decision -> {
                var refusalReason =
                        Objects.requireNonNull(
                                decision.refusalReason(),
                                "Rejected decision must include a refusal reason.");

                log.atDebug()
                        .addKeyValue("yesNoProbability", decision.yesNo().probability())
                        .addKeyValue("decisionReason", decision.refusalReason())
                        .addKeyValue("decisionDetail", decision.refusalDetail())
                        .log("Document chunk did not pass the relevance decision.");

                yield ChunkDecision.rejected(toChunkRejectionReason(refusalReason));
            }
        };
    }

    private ChunkDecision.RejectionReason toChunkRejectionReason(
            DocumentDecisionOutcome.RefusalReason refusalReason) {
        return switch (refusalReason) {
            case MODEL_REFUSAL -> ChunkDecision.RejectionReason.MODEL_REFUSAL;
            case BELOW_YES_NO_THRESHOLD -> ChunkDecision.RejectionReason.BELOW_THRESHOLD;
        };
    }
}
