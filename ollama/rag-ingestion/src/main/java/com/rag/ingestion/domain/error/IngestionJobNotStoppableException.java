package com.rag.ingestion.domain.error;

public class IngestionJobNotStoppableException extends RuntimeException {

    public IngestionJobNotStoppableException(String jobName) {
        super("No stoppable ingestion execution found for job [%s].".formatted(jobName));
    }
}
