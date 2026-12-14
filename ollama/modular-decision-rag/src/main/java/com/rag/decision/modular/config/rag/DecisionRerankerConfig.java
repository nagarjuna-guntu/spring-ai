package com.rag.decision.modular.config.rag;

import com.rag.decision.modular.config.prompts.PromptResourceReader;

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
                .text(PromptResourceReader.readRequiredPrompt(question.text()))
                .whenYes(PromptResourceReader.readRequiredPrompt(question.whenYes()))
                .whenNo(PromptResourceReader.readRequiredPrompt(question.whenNo()))
                .build();
    }

    public record YesNoQuestionConfig(
            @NotNull Resource text, @NotNull Resource whenYes, @NotNull Resource whenNo) {}
}
