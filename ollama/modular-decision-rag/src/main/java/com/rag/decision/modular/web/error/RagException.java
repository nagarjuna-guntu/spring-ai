package com.rag.decision.modular.web.error;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;

import java.util.Objects;

@NullMarked
public abstract sealed class RagException extends RuntimeException
        permits RagException.InvalidQuery,
                RagException.RetrievalUnavailable,
                RagException.AiGenerationFailed {

    private final HttpStatus status;
    private final String errorCode;

    protected RagException(
            HttpStatus status, String errorCode, String message, @Nullable Throwable cause) {
        super(Objects.requireNonNull(message, "message must not be null"), cause);
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    }

    public HttpStatus status() {
        return status;
    }

    public String errorCode() {
        return errorCode;
    }

    // InvalidQuery (400) — bad query text, unsupported filter expressions,
    // or invalid topK/parameters.
    public static final class InvalidQuery extends RagException {

        public InvalidQuery(String message) {
            this("INVALID_QUERY", message, null);
        }

        public InvalidQuery(String errorCode, String message, @Nullable Throwable cause) {
            super(HttpStatus.BAD_REQUEST, errorCode, message, cause);
        }
    }

    // RetrievalUnavailable (503) — pgvector or Lucene index/search failures.
    public static final class RetrievalUnavailable extends RagException {

        private final String backend;

        public RetrievalUnavailable(String message) {
            this("RETRIEVAL_UNAVAILABLE", message, null);
        }

        public RetrievalUnavailable(String backend, String message, @Nullable Throwable cause) {
            super(HttpStatus.SERVICE_UNAVAILABLE, "RETRIEVAL_UNAVAILABLE", message, cause);
            this.backend = Objects.requireNonNull(backend, "backend must not be null");
        }

        public String backend() {
            return backend;
        }
    }

    // AiGenerationFailed (502 / 504) — Ollama / ChatClient generation
    // or structured-output failures.
    public static final class AiGenerationFailed extends RagException {

        private final String operation;

        public AiGenerationFailed(
                String operation, String message, boolean timeout, @Nullable Throwable cause) {
            super(
                    timeout ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY,
                    timeout ? "AI_GATEWAY_TIMEOUT" : "AI_GENERATION_FAILED",
                    message,
                    cause);
            this.operation = Objects.requireNonNull(operation, "operation must not be null");
        }

        public static AiGenerationFailed timeout(
                String operation, String message, @Nullable Throwable cause) {
            return new AiGenerationFailed(operation, message, true, cause);
        }

        public static AiGenerationFailed failure(
                String operation, String message, @Nullable Throwable cause) {
            return new AiGenerationFailed(operation, message, false, cause);
        }

        public String operation() {
            return operation;
        }
    }
}
