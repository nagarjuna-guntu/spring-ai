package com.rag.ingestion.batch.common;

import com.rag.ingestion.config.common.DecisionFilterProperties;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.question.*;

import java.util.LinkedHashMap;
import java.util.List;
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
        validateProbability("yesNoScoreThreshold", yesNoScoreThreshold);
        validateProbability("minChoiceProbability", minChoiceProbability);
    }

    private static void validateProbability(String fieldName, double value) {
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(
                    "%s must be between 0.0 and 1.0.".formatted(fieldName));
        }
    }

    private static YesNoQuestion yesNoQuestionFrom(DecisionFilterProperties.YesNoProps yesNoProps) {
        return YesNoQuestion.builder()
                .text(yesNoProps.questionText())
                .whenYes(yesNoProps.whenYes())
                .whenNo(yesNoProps.whenNo())
                .build();
    }

    private static @Nullable ChoiceQuestion choiceQuestionFrom(
            DecisionFilterProperties.@Nullable ChoiceProps choiceProps) {
        return switch (choiceProps) {
            case DecisionFilterProperties.ChoiceProps(var enabled, var questionText, var options, _)
                    when enabled ->
                    ChoiceQuestion.builder().text(questionText).options(options).build();
            case DecisionFilterProperties.ChoiceProps _ -> null;
            case null -> null;
        };
    }

    public static double choiceThresholdFrom(
            DecisionFilterProperties.@Nullable ChoiceProps choiceProps) {
        return switch (choiceProps) {
            case DecisionFilterProperties.ChoiceProps(var enabled, _, _, var minProbability)
                    when enabled ->
                    minProbability;
            case DecisionFilterProperties.ChoiceProps _ -> 0.0;
            case null -> 0.0;
        };
    }

    public static @Nullable ScoreQuestion scoreQuestionFrom(
            DecisionFilterProperties.@Nullable ScoreProps scoreProps) {

        return switch (scoreProps) {
            case DecisionFilterProperties.ScoreProps(var enabled, var text, var levels)
                    when enabled ->
                    ScoreQuestion.builder().text(text).levels(scoreLevelsFrom(levels)).build();
            case DecisionFilterProperties.ScoreProps _ -> null;
            case null -> null;
        };
    }

    private static List<ScoreLevel> scoreLevelsFrom(
            List<DecisionFilterProperties.ScoreProps.ScoreLevelProps> levels) {
        return levels.stream()
                .map(level ->
                        ScoreLevel.builder()
                                .label(level.label())
                                .description(level.description())
                                .build())
                .toList();
    }

    public static void putIfNonNull(
            Map<String, DecisionQuestion> questions,
            String key,
            @Nullable DecisionQuestion question) {

        if (question != null) {
            questions.put(key, question);
        }
    }

    public static DocumentDecisionPolicy fromDecisionProperties(DecisionFilterProperties props) {
        Objects.requireNonNull(props, "DecisionFilterProperties must not be null");
        return new DocumentDecisionPolicy(
                props.enabled(),
                props.minYesNoScore(),
                yesNoQuestionFrom(props.yesNo()),
                choiceQuestionFrom(props.choice()),
                choiceThresholdFrom(props.choice()),
                scoreQuestionFrom(props.score()));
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
