package com.rag.ingestion.config.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

import java.util.List;
import java.util.Map;

public record DecisionFilterProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("0.55") @DecimalMin("0.0") @DecimalMax("1.0") double minYesNoScore,
        @Name("yes-no") @Valid @NotNull YesNoProps yesNo,
        @Name("choice") @Valid @Nullable ChoiceProps choice,
        @Name("score") @Valid @Nullable ScoreProps score) {

    public record YesNoProps(
            @NotBlank String questionText, @NotBlank String whenYes, @NotBlank String whenNo) {}

    public record ChoiceProps(
            @DefaultValue("true") boolean enabled,
            @NotBlank String questionText,
            @Size(min = 2, message = "ChoiceQuestion requires at least 2 options.")
                    @NotNull(message = "ChoiceQuestion options must not be null.")
                    Map<@NotBlank String, @Nullable String> options,
            @DefaultValue("0.50") @DecimalMin("0.0") @DecimalMax("1.0") double minProbability) {}

    public record ScoreProps(
            @DefaultValue("true") boolean enabled,
            @NotBlank String questionText,
            @Size(min = 2, message = "ScoreQuestion requires at least 2 levels.")
                    List<@Valid ScoreLevelProps> levels) {

        public record ScoreLevelProps(@NotBlank String label, @Nullable String description) {}
    }
}
