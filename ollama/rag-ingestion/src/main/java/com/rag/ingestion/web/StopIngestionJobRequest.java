package com.rag.ingestion.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StopIngestionJobRequest(
        @NotNull(message = "ingestionType is required") IngestionType ingestionType,
        @Size(max = 200, message = "reason must be at most 200 characters") String reason) {}
