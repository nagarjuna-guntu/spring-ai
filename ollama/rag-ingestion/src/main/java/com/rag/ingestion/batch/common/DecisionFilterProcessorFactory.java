package com.rag.ingestion.batch.common;

import com.rag.ingestion.config.common.DecisionFilterProperties;

import io.micrometer.core.instrument.MeterRegistry;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

import java.util.Objects;

@NullMarked
@Component
@Slf4j
public class DecisionFilterProcessorFactory {
    private final DecisionModelClient decisionModelClient;
    private final DocumentMapper documentMapper;
    private final MeterRegistry meterRegistry;

    public DecisionFilterProcessorFactory(
            DecisionModelClient decisionModelClient,
            DocumentMapper documentMapper,
            MeterRegistry meterRegistry) {
        this.decisionModelClient =
                Objects.requireNonNull(decisionModelClient, "decisionModel must not be null");
        this.documentMapper =
                Objects.requireNonNull(documentMapper, "documentMapper must not be null");
        this.meterRegistry =
                Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
    }

    public DocumentDecisionFilterItemProcessor createProcessor(
            DecisionFilterProperties decisionFilterProperties, String domainTag) {
        Objects.requireNonNull(decisionFilterProperties, "properties must not be null");
        Objects.requireNonNull(domainTag, "domainTag must not be null");

        DocumentDecisionPolicy decisionPolicy =
                DocumentDecisionPolicy.fromDecisionProperties(decisionFilterProperties);

        logDecisionPolicy(domainTag, decisionPolicy);

        ChunkDecisionEvaluator chunkDecisionEvaluator =
                new ChunkDecisionEvaluator(
                        decisionModelClient, documentMapper, domainTag, meterRegistry);

        return new DocumentDecisionFilterItemProcessor(
                decisionPolicy, chunkDecisionEvaluator, domainTag, meterRegistry);
    }

    private void logDecisionPolicy(String domainTag, DocumentDecisionPolicy decisionPolicy) {
        var questions = decisionPolicy.toQuestionMap();
        log.atDebug()
                .addKeyValue("domain", domainTag)
                .addKeyValue("policyEnabled", decisionPolicy.enabled())
                .addKeyValue("choiceEnabled", decisionPolicy.hasChoiceQuestion())
                .addKeyValue("scoreEnabled", decisionPolicy.hasScoreQuestion())
                .addKeyValue("questionCount", questions.size())
                .addKeyValue("questionKeys", questions.keySet())
                .addKeyValue("minYesNoScore", decisionPolicy.yesNoScoreThreshold())
                .addKeyValue("minChoiceProbability", decisionPolicy.minChoiceProbability())
                .log("Initialized document decision policy.");
    }
}
