package com.rag.ingestion.domain.error;

public class IngestionJobAlreadyRunningException extends RuntimeException {

    public IngestionJobAlreadyRunningException(String jobName) {
        super("An ingestion execution is already active for job [%s].".formatted(jobName));
    }
}
