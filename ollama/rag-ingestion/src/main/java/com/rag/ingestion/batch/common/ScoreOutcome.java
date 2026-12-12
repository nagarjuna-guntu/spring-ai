package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.*;

@NullMarked
public record ScoreOutcome(boolean passed, @Nullable Double value, @Nullable Integer nearestLevel) {
    public static final ScoreOutcome NONE = new ScoreOutcome(false, null, null);

    public static ScoreOutcome from(DecisionResponse response, DocumentDecisionPolicy policy) {
        String scoreKey = DocumentDecisionPolicy.SCORE_KEY;
        return policy.isScoreDecisionEnabled() && response.hasAnswer(scoreKey)
                ? fromAnswer(response.getAnswer(scoreKey))
                : NONE;
    }

    private static ScoreOutcome fromAnswer(DecisionAnswer answer) {
        return switch (answer) {
            case ScoreAnswer score ->
                    new ScoreOutcome(true, score.getValue(), score.getNearestLevel());
            case RefusalAnswer _ -> NONE;
            case YesNoAnswer _, ChoiceAnswer _ ->
                    throw new IllegalStateException("Unexpected answer type for score question");
        };
    }
}
