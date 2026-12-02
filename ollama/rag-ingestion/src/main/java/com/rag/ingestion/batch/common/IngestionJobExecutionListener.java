package com.rag.ingestion.batch.common;

import com.rag.ingestion.domain.tracking.IngestedFileLogTrackingManager;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NonNull;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class IngestionJobExecutionListener implements JobExecutionListener {

    private static final String INGESTION_REQUEST_ID = "ingestionRequestId";

    private final IngestedFileLogTrackingManager ingestedFileLogTrackingManager;

    public IngestionJobExecutionListener(
            IngestedFileLogTrackingManager ingestedFileLogTrackingManager) {
        this.ingestedFileLogTrackingManager = ingestedFileLogTrackingManager;
    }

    private static Throwable getFailure(JobExecution jobExecution, String jobName) {

        List<Throwable> failureExceptions = jobExecution.getAllFailureExceptions();

        return switch (failureExceptions) {
            case List<Throwable> exceptions when !exceptions.isEmpty() -> exceptions.getFirst();
            case List<Throwable> _ when jobExecution.getStatus() == BatchStatus.STOPPED ->
                    new IllegalStateException(
                            "Ingestion job [%s] was stopped on request.".formatted(jobName));
            case List<Throwable> _ ->
                    new IllegalStateException(
                            "Ingestion job [%s] failed without a recorded exception."
                                    .formatted(jobName));
        };
    }

    @Override
    public void afterJob(@NonNull JobExecution jobExecution) {
        String jobName = jobExecution.getJobInstance().getJobName();
        String ingestionRequestId =
                jobExecution.getJobParameters().getString(INGESTION_REQUEST_ID, "N/A");

        switch (jobExecution.getStatus()) {
            case FAILED, STOPPED, ABANDONED -> handleUnsuccessfulJob(jobExecution, jobName);
            case COMPLETED ->
                    log.atDebug()
                            .addKeyValue("jobName", jobName)
                            .addKeyValue("jobExecutionId", jobExecution.getId())
                            .addKeyValue("ingestionRequestId", ingestionRequestId)
                            .log("Ingestion job completed successfully; no cleanup needed.");

            default ->
                    log.atWarn()
                            .addKeyValue("jobName", jobName)
                            .addKeyValue("jobExecutionId", jobExecution.getId())
                            .addKeyValue("ingestionRequestId", ingestionRequestId)
                            .addKeyValue("jobStatus", jobExecution.getStatus())
                            .log("Ingestion job completed with unexpected status.");
        }
    }

    private void handleUnsuccessfulJob(@NonNull JobExecution jobExecution, String jobName) {

        switch (jobExecution.getJobParameters().getString(INGESTION_REQUEST_ID)) {
            case String ingestionRequestId when !ingestionRequestId.isBlank() ->
                    markRemainingFilesFailed(jobExecution, jobName, ingestionRequestId);
            case null, default -> logMissingParameter(jobName, jobExecution.getId());
        }
    }

    private void markRemainingFilesFailed(
            JobExecution jobExecution, String jobName, String ingestionRequestId) {

        Throwable failure = getFailure(jobExecution, jobName);

        try {

            int updatedCount =
                    ingestedFileLogTrackingManager.markProcessingFilesFailed(
                            ingestionRequestId, failure);

            if (jobExecution.getStatus() == BatchStatus.STOPPED) {
                log.atWarn()
                        .addKeyValue("jobName", jobName)
                        .addKeyValue("ingestionRequestId", ingestionRequestId)
                        .addKeyValue("updatedCount", updatedCount)
                        .log("Ingestion job stopped; marked remaining PROCESSING files as FAILED.");
            } else {
                log.atError()
                        .setCause(failure)
                        .addKeyValue("jobName", jobName)
                        .addKeyValue("ingestionRequestId", ingestionRequestId)
                        .addKeyValue("updatedCount", updatedCount)
                        .log("Ingestion job failed; marked remaining PROCESSING files as FAILED.");
            }

        } catch (RuntimeException e) {
            // Do not hide the original job failure if tracking cleanup also fails.
            log.atError()
                    .setCause(e)
                    .addKeyValue("jobName", jobName)
                    .addKeyValue("ingestionRequestId", ingestionRequestId)
                    .log("Failed to update remaining PROCESSING tracking records.");
        }
    }

    private void logMissingParameter(String jobName, Long jobExecutionId) {
        log.atError()
                .addKeyValue("jobName", jobName)
                .addKeyValue("jobExecutionId", jobExecutionId)
                .addKeyValue("missingParam", INGESTION_REQUEST_ID)
                .log(
                        "Cannot update ingestion tracking records: required job parameter is missing.");
    }
}
