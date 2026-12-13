package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.answer.RefusalAnswer;
import org.springframework.ai.decision.answer.ScoreAnswer;
import org.springframework.ai.decision.answer.YesNoAnswer;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.util.Assert;

import java.util.Objects;

@NullMarked
public record DocumentDecisionOutcome(
        YesNoOutcome yesNo,
        ChoiceOutcome choice,
        ScoreOutcome score,
        @Nullable RefusalReason refusalReason,
        @Nullable String refusalDetail) {

    public DocumentDecisionOutcome {
        Assert.notNull(yesNo, "yesNo must not be null");
        Assert.notNull(choice, "choice must not be null");
        Assert.notNull(score, "score must not be null");
    }

    public static DocumentDecisionOutcome fromResponse(
            DecisionResponse response, DocumentDecisionPolicy policy) {
        Assert.notNull(response, "response must not be null");
        Assert.notNull(policy, "policy must not be null");
        return switch (response.getAnswer(DocumentDecisionPolicy.YES_NO_KEY)) {
            case RefusalAnswer refusal ->
                    dropped(
                            null,
                            RefusalReason.MODEL_REFUSAL,
                            formatRefusal(YesNoQuestion.class.getSimpleName(), refusal));
            case YesNoAnswer yesNo when !yesNo.isYes(policy.yesNoScoreThreshold()) ->
                    dropped(
                            yesNo.getProbability(),
                            RefusalReason.BELOW_YES_NO_THRESHOLD,
                            "Yes/No probability below threshold.");
            case YesNoAnswer yesNo ->
                    accepted(
                            YesNoOutcome.accepted(yesNo.getProbability()),
                            ChoiceOutcome.from(response, policy),
                            ScoreOutcome.from(response, policy));
            case ChoiceAnswer _, ScoreAnswer _ ->
                    throw new IllegalStateException("Unexpected answer type for yes_no question");
        };
    }

    private static DocumentDecisionOutcome accepted(
            YesNoOutcome yesNo, ChoiceOutcome choice, ScoreOutcome score) {

        return new DocumentDecisionOutcome(yesNo, choice, score, null, null);
    }

    private static DocumentDecisionOutcome dropped(
            @Nullable Double yesNoProbability, RefusalReason refusalReason, String refusalDetail) {
        return new DocumentDecisionOutcome(
                YesNoOutcome.failed(yesNoProbability),
                ChoiceOutcome.NONE,
                ScoreOutcome.NONE,
                refusalReason,
                refusalDetail);
    }

    private static String formatRefusal(String stage, RefusalAnswer refusal) {
        String reason = refusal.getReason();
        return (reason == null || reason.isBlank())
                ? stage + " question refused by decision model"
                : stage + " question refused: " + reason;
    }

    public boolean isAccepted() {
        return Objects.isNull(refusalReason) && yesNo.passed();
    }

    public enum RefusalReason {
        MODEL_REFUSAL,
        BELOW_YES_NO_THRESHOLD
    }
}
