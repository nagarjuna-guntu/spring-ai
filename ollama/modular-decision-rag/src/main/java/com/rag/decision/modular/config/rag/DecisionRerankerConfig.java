package com.rag.decision.modular.config.rag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;

public record DecisionRerankerConfig(
        @Positive @DefaultValue("4") int concurrencyLimit,
        @DefaultValue("false") boolean enableVirtualThreads,
        @Positive @DefaultValue("6") int topK,
        @DefaultValue("0.50") double minimumScore,
        @Positive @DefaultValue("2") long timeout,
        @Valid @NotNull YesNoQuestionConfig question) {

    public YesNoQuestion toYesNoQuestion() {
        return YesNoQuestion.builder()
                .text(PromptResources.read(question.text()))
                .whenYes(PromptResources.read(question.whenYes()))
                .whenNo(PromptResources.read(question.whenNo()))
                .build();
    }

    public record YesNoQuestionConfig(
            @NotNull Resource text, @NotNull Resource whenYes, @NotNull Resource whenNo) {}
}
