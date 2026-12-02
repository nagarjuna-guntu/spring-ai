package com.example.documentloader;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "etl.pipeline")
@Validated
public record ETLPipelineProperties(
        @Positive @DefaultValue("20") long timeoutSeconds,
        @Positive @DefaultValue("100") int backpressureBufferSize,
        @Name("title-determiner") @Valid @NotNull TitleDeterminerProps titleDeterminerProps,
        @Name("vector-store") @Valid @NotNull VectorStoreProps vectorStoreProps,
        @Name("token-splitter") @Valid @NotNull TokenSplitterProps tokenSplitterProps) {

    public record TitleDeterminerProps(
            @Positive @DefaultValue("3") int chunkLimit,
            @Positive @DefaultValue("2000") long timeoutSeconds,
            @Positive @DefaultValue("2") int maxConcurrency) {}

    public record VectorStoreProps(
            @Positive @DefaultValue("25") int batchSize,
            @Positive @DefaultValue("2") int batchConcurrency,
            @Positive @DefaultValue("120") long timeoutSeconds) {}

    public record TokenSplitterProps(
            @Positive @DefaultValue("45") long timeoutSeconds,
            @Positive @DefaultValue("750") int chunkSize,
            @Positive @DefaultValue("350") int minChunkSizeChars,
            @Positive @DefaultValue("9000") int maxChunkSize) {}
}
