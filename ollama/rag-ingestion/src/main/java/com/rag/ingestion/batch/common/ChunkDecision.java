package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.springframework.ai.document.Document;

import java.util.Objects;

@NullMarked
public sealed interface ChunkDecision permits ChunkDecision.Accepted, ChunkDecision.Rejected {

    static ChunkDecision accepted(Document document) {
        return new Accepted(document);
    }

    static ChunkDecision rejected(RejectionReason reason) {
        return new Rejected(reason);
    }

    enum RejectionReason {
        BLANK_TEXT,
        MODEL_REFUSAL,
        BELOW_THRESHOLD
    }

    record Accepted(Document document) implements ChunkDecision {
        public Accepted {
            Objects.requireNonNull(document, "document must not be null");
        }
    }

    record Rejected(RejectionReason reason) implements ChunkDecision {
        public Rejected {
            Objects.requireNonNull(reason, "reason must not be null");
        }
    }
}
