package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.*;

@NullMarked
public record ChoiceOutcome(boolean passed, @Nullable String value, @Nullable Double probability) {
    public static final ChoiceOutcome NONE = new ChoiceOutcome(false, null, null);

    public static ChoiceOutcome from(DecisionResponse response, DocumentDecisionPolicy policy) {

        String choiceKey = DocumentDecisionPolicy.CHOICE_KEY;
        return policy.isChoiceDecisionEnabled() && response.hasAnswer(choiceKey)
                ? fromAnswer(response.getAnswer(choiceKey), policy.minChoiceProbability())
                : NONE;
    }

    private static ChoiceOutcome fromAnswer(DecisionAnswer answer, double minProbability) {
        return switch (answer) {
            case ChoiceAnswer choiceAnswer -> {
                Double probability = resolveChoiceProbability(choiceAnswer);
                yield toChoiceOutcome(choiceAnswer, probability, minProbability);
            }
            case RefusalAnswer _ -> NONE;
            case YesNoAnswer _, ScoreAnswer _ ->
                    throw new IllegalStateException("Unexpected answer type for choice question");
        };
    }

    private static ChoiceOutcome toChoiceOutcome(
            ChoiceAnswer answer, @Nullable Double choiceProbability, double minChoiceProbability) {
        var passed = choiceProbability != null && choiceProbability >= minChoiceProbability;
        return new ChoiceOutcome(passed, passed ? answer.getValue() : null, choiceProbability);
    }

    private static @Nullable Double resolveChoiceProbability(ChoiceAnswer answer) {
        return answer.getProbability() != null ? answer.getProbability() : answer.getConfidence();
    }
}
