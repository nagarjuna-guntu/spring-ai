package com.rag.ingestion.web.error;

import com.rag.ingestion.domain.error.IngestionJobAlreadyRunningException;
import com.rag.ingestion.domain.error.IngestionJobExecutionNotFoundException;
import com.rag.ingestion.domain.error.IngestionJobNotStoppableException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class IngestionJobExceptionHandler {

    @ExceptionHandler(IngestionJobAlreadyRunningException.class)
    public ProblemDetail handleIngestionJobAlreadyRunning(
            IngestionJobAlreadyRunningException exception) {
        String detail =
                StringUtils.hasText(exception.getMessage())
                        ? exception.getMessage()
                        : "Ingestion job already running";
        return ProblemDetailFactory.create(
                HttpStatus.CONFLICT,
                "INGESTION_JOB_ALREADY_RUNNING",
                "Ingestion job already running",
                detail);
    }

    @ExceptionHandler(IngestionJobNotStoppableException.class)
    public ProblemDetail handleIngestionJobNotStoppable(
            IngestionJobNotStoppableException exception) {
        String detail =
                StringUtils.hasText(exception.getMessage())
                        ? exception.getMessage()
                        : "No stoppable ingestion job";
        return ProblemDetailFactory.create(
                HttpStatus.CONFLICT,
                "INGESTION_JOB_NOT_STOPPABLE",
                "No stoppable ingestion job",
                detail);
    }

    @ExceptionHandler(IngestionJobExecutionNotFoundException.class)
    public ProblemDetail handleIngestionJobExecutionNotFound(
            IngestionJobExecutionNotFoundException exception) {
        return ProblemDetailFactory.create(
                HttpStatus.NOT_FOUND,
                "INGESTION_JOB_EXECUTION_NOT_FOUND",
                "Ingestion job execution not found",
                exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleInvalidRequest(MethodArgumentNotValidException exception) {
        Map<String, List<String>> errors = new LinkedHashMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            errors.computeIfAbsent(fieldError.getField(), ignored -> new ArrayList<>())
                    .add(fieldError.getDefaultMessage());
        }
        ProblemDetail problemDetail =
                ProblemDetailFactory.create(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_INGESTION_REQUEST",
                        "Invalid ingestion request",
                        "One or more request fields are invalid.");
        problemDetail.setProperty("errors", errors);
        return problemDetail;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableRequest(HttpMessageNotReadableException exception) {
        return ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST_BODY",
                "Invalid request body",
                "Request body is missing or malformed.");
    }
}
