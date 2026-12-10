package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.input.DecisionInput;
import org.springframework.ai.decision.question.DecisionQuestion;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

@NullMarked
@Component
public class DecisionModelClient {
    private final DecisionModel decisionModel;

    public DecisionModelClient(DecisionModel decisionModel) {
        this.decisionModel =
                Objects.requireNonNull(decisionModel, "decisionModel must not be null");
    }

    @ConcurrencyLimit(limitString = "${app.ingestion.decision.max-concurrency:1}")
    public DecisionResponse decide(String text, Map<String, DecisionQuestion> questions) {
        return decisionModel.call(text, questions);
    }

    @ConcurrencyLimit(4)
    public DecisionResponse decide(DecisionInput input, Map<String, DecisionQuestion> questions) {
        return decisionModel.call(input, questions);
    }
}
