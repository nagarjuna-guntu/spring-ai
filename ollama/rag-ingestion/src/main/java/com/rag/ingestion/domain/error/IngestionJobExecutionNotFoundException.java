package com.rag.ingestion.domain.error;

public class IngestionJobExecutionNotFoundException extends RuntimeException {

    public IngestionJobExecutionNotFoundException(long executionId) {
        super("No ingestion execution found with ID [%d].".formatted(executionId));
    }
}
