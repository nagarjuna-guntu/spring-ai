package com.rag.decision.modular.config.common;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.join.DocumentJoiner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@NullMarked
@Slf4j
public class ReciprocalRankFusionPreservingDocumentJoiner implements DocumentJoiner {

    public ReciprocalRankFusionPreservingDocumentJoiner() {}

    public static Builder builder() {
        return new Builder();
    }

    private static List<String> documentIds(List<Document> joinedDocuments) {
        return joinedDocuments.stream().map(Document::getId).toList();
    }

    @Override
    public List<Document> join(Map<Query, List<List<Document>>> documentsForQuery) {

        Map<String, Document> uniqueById = new LinkedHashMap<>();

        documentsForQuery.values().stream()
                .flatMap(List::stream)
                .flatMap(List::stream)
                .forEach(document -> uniqueById.putIfAbsent(document.getId(), document));

        var joinedDocuments = List.copyOf(uniqueById.values());

        log.atDebug()
                .addKeyValue("queryCount", documentsForQuery.size())
                .addKeyValue("joinedCount", joinedDocuments.size())
                .addKeyValue("joinedDocIds", documentIds(joinedDocuments))
                .log("Joined documents across expanded queries.");
        return joinedDocuments;
    }

    public static final class Builder {

        private Builder() {}

        public ReciprocalRankFusionPreservingDocumentJoiner build() {
            return new ReciprocalRankFusionPreservingDocumentJoiner();
        }
    }
}
