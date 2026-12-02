package com.example.documentloader;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.ai.decision.question.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@ConfigurationProperties(prefix = "etl.decision")
@Validated
public record ChunkDecisionProperties(
        @DefaultValue("true") boolean enabled,
        @DecimalMin("0.0") @DecimalMax("1.0") @DefaultValue("0.55") double minConfidence,
        @Positive @DefaultValue("100") int minTextLengthChars,
        @Positive @DefaultValue("300") long timeoutSeconds,
        @Name("yes-no") @Valid @NotNull YesNoProps yesNo,
        @Name("choice") @Valid @NotNull ChoiceProps choice,
        @Name("score") @Valid @NotNull ScoreProps score) {

    public static final String YES_NO_KEY = "yes_no";
    public static final String CHOICE_KEY = "category";
    public static final String SCORE_KEY = "scale";

    public Map<String, DecisionQuestion> toQuestions() {
        Map<String, DecisionQuestion> qMap = new LinkedHashMap<>();

        qMap.put(YES_NO_KEY, yesNo.toQuestion());

        if (choice.enabled()) {
            qMap.put(CHOICE_KEY, choice.toQuestion());
        }
        if (score.enabled()) {
            qMap.put(SCORE_KEY, score.toQuestion());
        }
        return Map.copyOf(qMap);
    }

    public record YesNoProps(
            @NotBlank
                    @DefaultValue(
                            "Does this text explain how to play, set up, or score the board game?")
                    String questionText,
            @NotBlank
                    @DefaultValue(
                            "The text gives clear game play rules, mechanics, turn order, card/resource handling, setup steps, player actions, or scoring.")
                    String whenYes,
            @NotBlank
                    @DefaultValue(
                            "The text is a cover page, table of contents, credits, copyright notice, component list without rules/instructions, or incomplete fragment.")
                    String whenNo) {

        public YesNoQuestion toQuestion() {
            return YesNoQuestion.builder()
                    .text(questionText)
                    .whenYes(whenYes)
                    .whenNo(whenNo)
                    .build();
        }
    }

    public record ChoiceProps(
            @DefaultValue("true") boolean enabled,
            @NotBlank @DefaultValue("Which content type best describes this game rulebook passage?")
                    String questionText,
            @NotBlank @DefaultValue("boilerplate") String rejectCategory,
            @DecimalMin("0.0") @DecimalMax("1.0") @DefaultValue("0.50") double minProbability,
            @NotEmpty @Valid List<OptionProps> options) {

        public ChoiceQuestion toQuestion() {
            return ChoiceQuestion.builder()
                    .text(questionText)
                    .options(
                            options.stream()
                                    .collect(
                                            Collectors.toMap(
                                                    OptionProps::name, OptionProps::description)))
                    .build();
        }

        public record OptionProps(@NotBlank String name, @NotBlank String description) {}
    }

    public record ScoreProps(
            @DefaultValue("true") boolean enabled,
            @NotBlank
                    @DefaultValue(
                            "How self-contained and informative is this chunk for answering rule questions?")
                    String questionText,
            @DecimalMin("0.0") @DefaultValue("1") int minAcceptedLevel,
            @NotEmpty @Valid List<LevelProps> levels) {

        public ScoreQuestion toQuestion() {
            return ScoreQuestion.builder()
                    .text(questionText)
                    .levels(
                            levels.stream()
                                    .map(level ->
                                            ScoreLevel.builder()
                                                    .label(level.label())
                                                    .description(level.description())
                                                    .build())
                                    .toList())
                    .build();
        }

        public record LevelProps(@NotBlank String label, @NotBlank String description) {}
    }
}
