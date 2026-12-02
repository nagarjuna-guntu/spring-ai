package com.example.documentloader;

import lombok.extern.slf4j.Slf4j;

import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.answer.*;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentTransformer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Gatherers;

@Component
@Slf4j
public class DecisionChunkFilterTransformer implements DocumentTransformer {

    public static final String YES_NO_KEY = "yes_no";
    public static final String CHOICE_KEY = "category";
    public static final String SCORE_KEY = "scale";
    private static final int PREVIEW_MAX_CHARS = 80;

    private final DecisionModel decisionModel;
    private final FileUtilService fileUtilService;
    private final ChunkDecisionProperties decisionProperties;

    public DecisionChunkFilterTransformer(
            DecisionModel decisionModel,
            FileUtilService fileUtilService,
            ChunkDecisionProperties decisionProperties) {
        this.decisionModel = decisionModel;
        this.fileUtilService = fileUtilService;
        this.decisionProperties = decisionProperties;
    }

    @Override
    public List<Document> apply(List<Document> documents) {
        if (documents == null || documents.isEmpty() || !decisionProperties.enabled()) {
            return documents == null ? List.of() : documents;
        }
        String filePath = fileUtilService.findFilePath(documents);
        log.atInfo()
                .addKeyValue("filePath", filePath)
                .addKeyValue("totalChunks", documents.size())
                .log("Chunk quality filtering STARTED.");

        List<Document> retainedDocs =
                documents.stream()
                        .map(doc -> evaluateChunk(doc, filePath))
                        .flatMap(Optional::stream)
                        .toList();

        int droppedDocCount = documents.size() - retainedDocs.size();
        log.atInfo()
                .addKeyValue("filePath", filePath)
                .addKeyValue("totalChunkCount", documents.size())
                .addKeyValue("retainedChunkCount", retainedDocs.size())
                .addKeyValue("droppedChunkCount", droppedDocCount)
                .log("Chunk quality filtering COMPLETED.");
        return retainedDocs;
    }

    private Optional<Document> evaluateChunk(Document document, String filePath) {
        return switch (document.getText()) {
            case null -> {
                log.atDebug().addKeyValue("filePath", filePath).log("Dropped null-text chunk.");
                yield Optional.empty();
            }
            case String text
                    when text.isBlank()
                            || text.strip().length() < decisionProperties.minTextLengthChars() -> {
                log.atDebug()
                        .addKeyValue("filePath", filePath)
                        .addKeyValue("chunk-length", text.strip().length())
                        .log("Dropped short/blank chunk.");
                yield Optional.empty();
            }
            case String text -> askDecisionModel(document, text, filePath);
        };
    }

    private Optional<Document> askDecisionModel(Document document, String text, String filePath) {

        var answers = decisionModel.call(text, decisionProperties.toQuestions()).getAnswers();

        if (answers.isEmpty()) {
            return Optional.empty();
        }

        return answers.entrySet().stream()
                .gather(
                        Gatherers.fold(
                                () -> ChunkDecisionOutcome.init(decisionProperties),
                                this::accumulateDecisionOutcome))
                .findFirst()
                .flatMap(decisionOutcome -> toDocument(decisionOutcome, document, text, filePath));
    }

    private Optional<Document> toDocument(
            ChunkDecisionOutcome decisionOutcome, Document document, String text, String filePath) {

        if (decisionOutcome.isAccepted()) {
            return Optional.of(decisionOutcome.withDecisionMetadata(document));
        }

        log.atDebug()
                .addKeyValue("filePath", filePath)
                .addKeyValue("yesNoPassed", decisionOutcome.yesNoPassed())
                .addKeyValue("yesNoProb", decisionOutcome.yesNoProbability())
                .addKeyValue("choice", decisionOutcome.choiceValue())
                .addKeyValue("choiceProb", decisionOutcome.choiceProbability())
                .addKeyValue("choicePassed", decisionOutcome.choicePassed())
                .addKeyValue("score", decisionOutcome.scoreValue())
                .addKeyValue("scoreLevel", decisionOutcome.scoreNearestLevel())
                .addKeyValue("scorePassed", decisionOutcome.scorePassed())
                .addKeyValue("refusal", decisionOutcome.refusalReason())
                .addKeyValue("preview", buildPreview(text))
                .log("Dropped low-signal chunk.");

        return Optional.empty();
    }

    private ChunkDecisionOutcome accumulateDecisionOutcome(
            ChunkDecisionOutcome initialDecisionOutcome,
            Map.Entry<String, DecisionAnswer> answerEntry) {
        var answerKey = answerEntry.getKey();
        return switch (answerEntry.getValue()) {
            case YesNoAnswer yesNo when YES_NO_KEY.equals(answerKey) ->
                    initialDecisionOutcome.toBuilder()
                            .yesNoProbability(yesNo.getProbability())
                            .yesNoPassed(yesNo.isYes(decisionProperties.minConfidence()))
                            .build();

            case ChoiceAnswer choice when CHOICE_KEY.equals(answerKey) -> {
                String selected = choice.getValue();
                Double probability = choice.getProbability();
                boolean notRejected =
                        !decisionProperties.choice().rejectCategory().equals(selected);
                boolean meetsMinProb =
                        probability == null
                                || probability >= decisionProperties.choice().minProbability();
                yield initialDecisionOutcome.toBuilder()
                        .choiceValue(selected)
                        .choiceProbability(probability)
                        .choicePassed(notRejected && meetsMinProb)
                        .build();
            }
            case ScoreAnswer score when SCORE_KEY.equals(answerKey) -> {
                int nearestLevel = score.getNearestLevel();
                yield initialDecisionOutcome.toBuilder()
                        .scoreValue(score.getValue())
                        .scoreNearestLevel(nearestLevel)
                        .scorePassed(nearestLevel >= decisionProperties.score().minAcceptedLevel())
                        .build();
            }
            case RefusalAnswer refusal -> {
                String detail =
                        refusal.getReason() != null
                                ? answerKey + ": " + refusal.getReason()
                                : answerKey + " (no reason provided)";
                yield initialDecisionOutcome.toBuilder().refusalReason(detail).build();
            }
            case YesNoAnswer _, ChoiceAnswer _, ScoreAnswer _ -> initialDecisionOutcome;
        };
    }

    private String buildPreview(String text) {
        String stripped = text.strip();
        int end = Math.min(PREVIEW_MAX_CHARS, stripped.length());
        return stripped.substring(0, end).replaceAll("\\s+", " ");
    }
}
