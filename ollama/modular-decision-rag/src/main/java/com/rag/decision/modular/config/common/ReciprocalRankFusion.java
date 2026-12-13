package com.rag.decision.modular.config.common;

import org.springframework.ai.document.Document;
import org.springframework.util.Assert;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

public final class ReciprocalRankFusion {
    private static final int RRF_CONSTANT_K = 60;

    private ReciprocalRankFusion() {}

    // Implementation for reciprocal rank fusion
    public static List<Document> fuseRankedLists(List<List<Document>> documents, int topK) {

        // Inner record to hold document ID, document, and its RRF score
        record ScoredDocument(String documentId, Document document, double score) {

            static ScoredDocument of(Document document, int rankIndex) {
                String documentId = document.getId();
                Assert.hasText(documentId, "Document ID must not be null or empty.");
                double rrfScore = 1.0 / (RRF_CONSTANT_K + rankIndex + 1);
                return new ScoredDocument(documentId, document, rrfScore);
            }

            ScoredDocument mergeWith(ScoredDocument incoming) {
                Assert.isTrue(
                        this.documentId.equals(incoming.documentId),
                        "Document IDs must match for merging.");

                Map<String, Object> mergedMetadata = new HashMap<>(incoming.document.getMetadata());
                mergedMetadata.putAll(this.document.getMetadata());

                Document documentWithMergedMetadata =
                        this.document.mutate().metadata(mergedMetadata).build();

                return new ScoredDocument(
                        documentId, documentWithMergedMetadata, this.score + incoming.score);
            }
        }

        Map<String, ScoredDocument> fusedById = new HashMap<>();

        for (List<Document> documentList : documents) {
            IntStream.range(0, documentList.size())
                    .mapToObj(index -> ScoredDocument.of(documentList.get(index), index))
                    .forEach(scoredDocument ->
                            fusedById.merge(
                                    scoredDocument.documentId(),
                                    scoredDocument,
                                    ScoredDocument::mergeWith));
        }

        return fusedById.values().stream()
                .sorted(
                        Comparator.comparingDouble(ScoredDocument::score)
                                .reversed()
                                .thenComparing(ScoredDocument::documentId))
                .limit(topK)
                .map(ScoredDocument::document)
                .toList();
    }
}
