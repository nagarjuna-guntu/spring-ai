package com.rag.ingestion.batch.common;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

@Component
public class DocumentMapper {
    public static final String META_QUALITY_PASSED = "quality_passed";
    public static final String META_YES_NO_SCORE = "yes_no_score";
    public static final String META_CATEGORY = "category";
    public static final String META_CATEGORY_SCORE = "category_score";
    public static final String META_SCALE_SCORE = "scale_score";
    public static final String META_SCALE_LEVEL = "scale_level";
    private static final String META_SOURCE_ID = "sourceId";
    private final DocumentIdGenerator documentIdGenerator;

    public DocumentMapper(DocumentIdGenerator documentIdGenerator) {
        this.documentIdGenerator = documentIdGenerator;
    }

    public String sourceIdOf(Document document) {
        Assert.notNull(document, "Document cannot be null.");

        return switch (document.getMetadata().get(META_SOURCE_ID)) {
            case String sourceId when !sourceId.isBlank() -> sourceId;
            case null, default ->
                    throw new IllegalArgumentException(
                            "Document metadata must contain a non-blank String '%s'"
                                    .formatted(META_SOURCE_ID));
        };
    }

    public List<Document> toDocuments(
            List<Document> chunks, Map<String, Object> baseMetadata, String sourceId) {

        Assert.notEmpty(chunks, "Document chunks must not be empty");
        Assert.notEmpty(baseMetadata, "Base metadata must not be empty");
        Assert.hasText(sourceId, "Source ID must not be blank");

        return IntStream.range(0, chunks.size())
                .mapToObj(index -> toDocument(chunks.get(index), baseMetadata, sourceId, index))
                .toList();
    }

    public Document enrichWithDecisionOutcomeMetaData(
            Document originalDocument, DocumentDecisionOutcome decisionOutcome) {
        Assert.notNull(originalDocument, "Original document cannot be null");
        Assert.notNull(decisionOutcome, "Decision outcome cannot be null");

        var updatedMetadata = new HashMap<>(originalDocument.getMetadata());

        updatedMetadata.put(META_QUALITY_PASSED, true);
        putIfNonNull(updatedMetadata, META_YES_NO_SCORE, decisionOutcome.yesNo().probability());

        if (decisionOutcome.choice().passed()) {
            putIfNonNull(updatedMetadata, META_CATEGORY, decisionOutcome.choice().value());
            putIfNonNull(
                    updatedMetadata, META_CATEGORY_SCORE, decisionOutcome.choice().probability());
        }

        if (decisionOutcome.score().passed()) {
            putIfNonNull(updatedMetadata, META_SCALE_SCORE, decisionOutcome.score().value());
            putIfNonNull(updatedMetadata, META_SCALE_LEVEL, decisionOutcome.score().nearestLevel());
        }

        return originalDocument.mutate().metadata(updatedMetadata).build();
    }

    private void putIfNonNull(Map<String, Object> map, String key, @Nullable Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private Document toDocument(
            Document chunk, Map<String, Object> baseMetadata, String sourceId, int chunkIndex) {

        Assert.notNull(chunk, "Document chunk cannot be null");

        var metadata = new HashMap<>(chunk.getMetadata());
        metadata.putAll(baseMetadata);
        metadata.put(META_SOURCE_ID, sourceId);

        var documentId = documentIdGenerator.generate(sourceId, chunkIndex);

        return Document.builder()
                .id(documentId.toString())
                .text(chunk.getText())
                .metadata(metadata)
                .build();
    }
}
