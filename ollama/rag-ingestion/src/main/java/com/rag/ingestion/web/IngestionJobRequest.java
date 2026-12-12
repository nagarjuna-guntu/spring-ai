package com.rag.ingestion.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record IngestionJobRequest(
        @NotNull(message = "ingestionType is required") IngestionType ingestionType,
        @NotBlank(message = "requestLabel must not be blank")
                @Size(max = 100, message = "requestLabel must be at most 100 characters")
                String requestLabel) {}
