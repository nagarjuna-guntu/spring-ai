package com.rag.ingestion.batch.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public record YesNoOutcome(boolean passed, @Nullable Double probability) {

    public static YesNoOutcome accepted(double probability) {
        return new YesNoOutcome(true, probability);
    }

    public static YesNoOutcome failed(@Nullable Double probability) {
        return new YesNoOutcome(false, probability);
    }
}
