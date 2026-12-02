package com.rag.ingestion.config.common;

import com.rag.ingestion.batch.common.DocumentDecisionFilterItemProcessor;
import com.rag.ingestion.batch.common.DocumentDecisionPolicy;
import com.rag.ingestion.batch.common.DocumentMapper;

import io.micrometer.core.instrument.MeterRegistry;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.ScoreLevel;
import org.springframework.ai.decision.question.ScoreQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@NullMarked
@Component
public class DocumentDecisionFilterItemProcessorFactory {
    private final DecisionModel decisionModel;
    private final DocumentMapper documentMapper;
    private final MeterRegistry meterRegistry;

    public DocumentDecisionFilterItemProcessorFactory(
            DecisionModel decisionModel,
            DocumentMapper documentMapper,
            MeterRegistry meterRegistry) {
        this.decisionModel =
                Objects.requireNonNull(decisionModel, "decisionModel must not be null");
        this.documentMapper =
                Objects.requireNonNull(documentMapper, "documentMapper must not be null");
        this.meterRegistry =
                Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
    }

    private @Nullable ChoiceQuestion buildChoiceQuestion(
            DecisionFilterProperties.@Nullable ChoiceProps choiceProps) {
        return switch (choiceProps) {
            case DecisionFilterProperties.ChoiceProps(var enabled, var questionText, var options, _)
                    when enabled ->
                    ChoiceQuestion.builder().text(questionText).options(options).build();
            case null, default -> null;
        };
    }

    public DocumentDecisionFilterItemProcessor createProcessor(
            DecisionFilterProperties decisionFilterProperties, String domainTag) {
        Objects.requireNonNull(decisionFilterProperties, "properties must not be null");
        Objects.requireNonNull(domainTag, "domainTag must not be null");

        return new DocumentDecisionFilterItemProcessor(
                decisionModel,
                buildDecisionPolicy(decisionFilterProperties),
                documentMapper,
                domainTag,
                meterRegistry);
    }

    private DocumentDecisionPolicy buildDecisionPolicy(
            DecisionFilterProperties decisionProperties) {
        return new DocumentDecisionPolicy(
                decisionProperties.enabled(),
                decisionProperties.minYesNoScore(),
                buildYesNoQuestion(decisionProperties.yesNo()),
                buildChoiceQuestion(decisionProperties.choice()),
                resolveMinChoiceProbability(decisionProperties.choice()),
                buildScoreQuestion(decisionProperties.score()));
    }

    private @Nullable ScoreQuestion buildScoreQuestion(
            DecisionFilterProperties.@Nullable ScoreProps scoreProps) {
        return switch (scoreProps) {
            case DecisionFilterProperties.ScoreProps(var enabled, var questionText, var levels)
                    when enabled ->
                    buildScoreQuestion(questionText, levels);
            case null, default -> null;
        };
    }

    private ScoreQuestion buildScoreQuestion(
            String questionText,
            List<DecisionFilterProperties.ScoreProps.ScoreLevelProps> levelPropsList) {

        var scoreLevels =
                levelPropsList.stream()
                        .map(levelProp ->
                                ScoreLevel.builder()
                                        .label(levelProp.label())
                                        .description(levelProp.description())
                                        .build())
                        .toList();
        return ScoreQuestion.builder().text(questionText).levels(scoreLevels).build();
    }

    private double resolveMinChoiceProbability(
            DecisionFilterProperties.@Nullable ChoiceProps choiceProps) {
        return switch (choiceProps) {
            case DecisionFilterProperties.ChoiceProps(var enabled, _, _, var minProbability)
                    when enabled ->
                    minProbability;
            case null, default -> 0.0;
        };
    }

    private YesNoQuestion buildYesNoQuestion(DecisionFilterProperties.YesNoProps yesNoProps) {
        return YesNoQuestion.builder()
                .text(yesNoProps.questionText())
                .whenYes(yesNoProps.whenYes())
                .whenNo(yesNoProps.whenNo())
                .build();
    }
}
