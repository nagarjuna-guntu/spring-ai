package com.example.documentloader;

import lombok.Builder;

import org.springframework.ai.document.Document;

import java.util.HashMap;
import java.util.Map;

@Builder(toBuilder = true)
public record ChunkDecisionOutcome(
        boolean yesNoPassed,
        boolean choicePassed,
        boolean scorePassed,
        Double yesNoProbability,
        String choiceValue,
        Double choiceProbability,
        Double scoreValue,
        Integer scoreNearestLevel,
        String refusalReason) {

    public static final String META_QUALITY_PASSED = "quality_passed";
    public static final String META_YES_NO_SCORE = "yes_no_score";
    public static final String META_CATEGORY = "category";
    public static final String META_CATEGORY_SCORE = "category_score";
    public static final String META_SCALE_SCORE = "scale_score";
    public static final String META_SCALE_LEVEL = "scale_level";

    public static ChunkDecisionOutcome init(ChunkDecisionProperties decisionProperties) {
        return ChunkDecisionOutcome.builder()
                .yesNoPassed(false)
                .choicePassed(!decisionProperties.choice().enabled())
                .scorePassed(!decisionProperties.score().enabled())
                .build();
    }

    private static void putIfNonNull(Map<String, Object> metadata, String key, Object value) {
        if (value != null) {
            metadata.put(key, value);
        }
    }

    public boolean isAccepted() {
        return refusalReason == null && yesNoPassed && choicePassed && scorePassed;
    }

    public Document withDecisionMetadata(Document original) {
        var metadata = new HashMap<>(original.getMetadata());
        metadata.put(META_QUALITY_PASSED, true);

        putIfNonNull(metadata, META_YES_NO_SCORE, yesNoProbability);
        putIfNonNull(metadata, META_CATEGORY, choiceValue);
        putIfNonNull(metadata, META_CATEGORY_SCORE, choiceProbability);
        putIfNonNull(metadata, META_SCALE_SCORE, scoreValue);
        putIfNonNull(metadata, META_SCALE_LEVEL, scoreNearestLevel);

        return original.mutate().metadata(metadata).build();
    }
}
