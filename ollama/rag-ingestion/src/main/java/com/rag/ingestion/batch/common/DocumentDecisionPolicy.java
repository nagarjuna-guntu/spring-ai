package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.DecisionQuestion;
import org.springframework.ai.decision.question.ScoreQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@NullMarked
public record DocumentDecisionPolicy(
        boolean enabled,
        double yesNoScoreThreshold,
        YesNoQuestion yesNoQuestion,
        @Nullable ChoiceQuestion choiceQuestion,
        double minChoiceProbability,
        @Nullable ScoreQuestion scoreQuestion) {

    public static final String YES_NO_KEY = "yes_no";
    public static final String CHOICE_KEY = "choice";
    public static final String SCORE_KEY = "score";

    public DocumentDecisionPolicy {
        Objects.requireNonNull(yesNoQuestion, "yesNoQuestion must not be null");
    }

    public static void putIfNonNull(
            Map<String, DecisionQuestion> questions,
            String key,
            @Nullable DecisionQuestion question) {

        if (question != null) {
            questions.put(key, question);
        }
    }

    public boolean isChoiceDecisionEnabled() {
        return Objects.nonNull(choiceQuestion);
    }

    public boolean isScoreDecisionEnabled() {
        return Objects.nonNull(scoreQuestion);
    }

    public Map<String, DecisionQuestion> questions() {
        var questions = new LinkedHashMap<String, DecisionQuestion>();

        questions.put(YES_NO_KEY, yesNoQuestion);

        putIfNonNull(questions, CHOICE_KEY, choiceQuestion);
        putIfNonNull(questions, SCORE_KEY, scoreQuestion);

        return Map.copyOf(questions);
    }
}
