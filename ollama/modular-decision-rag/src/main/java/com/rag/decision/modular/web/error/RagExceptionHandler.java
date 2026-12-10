package com.rag.decision.modular.web.error;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@NullMarked
@Slf4j
public class RagExceptionHandler {

    @ExceptionHandler(RagException.class)
    public ProblemDetail handleRagException(RagException ex, ServletWebRequest request) {

        String details =
                StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "RAG request failed.";

        ProblemDetail problem =
                ProblemDetailFactory.create(
                        ex.status(), ex.errorCode(), ex.status().getReasonPhrase(), details);
        String path = request.getRequest().getRequestURI();
        String method = request.getHttpMethod().name();

        switch (ex) {
            case RagException.InvalidQuery _ -> {
                log.atWarn()
                        .addKeyValue("method", method)
                        .addKeyValue("path", path)
                        .addKeyValue("errorCode", ex.errorCode())
                        .addKeyValue("reason", details)
                        .log("Invalid RAG query rejected.");
            }
            case RagException.RetrievalUnavailable unavailable -> {
                problem.setProperty("backend", unavailable.backend());
                log.atError()
                        .addKeyValue("method", method)
                        .addKeyValue("path", path)
                        .addKeyValue("errorCode", ex.errorCode())
                        .addKeyValue("reason", details)
                        .log("RAG retrieval unavailable.");
            }
            case RagException.AiGenerationFailed failed -> {
                problem.setProperty("operator", failed.operation());
                log.atError()
                        .addKeyValue("method", method)
                        .addKeyValue("path", path)
                        .addKeyValue("errorCode", ex.errorCode())
                        .addKeyValue("reason", details)
                        .log("RAG AI generation failed.");
            }
        }
        return problem;
    }
}
