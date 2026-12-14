package com.rag.decision.modular.domain.games;

import com.rag.decision.modular.config.rag.RetrievalMetadataFilters;
import com.rag.decision.modular.domain.common.AssistantSessionIdFactory;
import com.rag.decision.modular.web.common.AssistantResponse;
import com.rag.decision.modular.web.games.BoardGameQuestion;

import lombok.extern.slf4j.Slf4j;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.Objects;

@Service
@Slf4j
public class BoardGameService {
    private static final String DOCUMENT_TYPE = "RULEBOOK";

    private final ChatClient chatClient;
    private final Advisor boardGameRagAdvisor;
    private final String systemPrompt;
    private final AssistantSessionIdFactory sessionIdFactory;

    public BoardGameService(
            @Qualifier("chatClient") ChatClient chatClient,
            @Qualifier("boardGameRagAdvisor") Advisor boardGameRagAdvisor,
            @Qualifier("boardGameSystemPrompt") String systemPrompt,
            AssistantSessionIdFactory sessionIdFactory) {
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient must not be null.");
        this.boardGameRagAdvisor =
                Objects.requireNonNull(
                        boardGameRagAdvisor, "boardGameRagAdvisor must not be null.");
        this.systemPrompt =
                Objects.requireNonNull(systemPrompt, "board game system prompt can not be null");
        Assert.hasText(systemPrompt, "board game system prompt can not be blank");
        this.sessionIdFactory =
                Objects.requireNonNull(sessionIdFactory, "sessionIdFactory must not be null.");
    }

    public AssistantResponse ask(BoardGameQuestion question, String loggedInUser) {
        Assert.notNull(question, "question must not be null.");
        Assert.hasText(question.question(), "question text must not be empty.");
        Assert.hasText(question.gameId(), "gameId must not be empty.");
        Assert.hasText(loggedInUser, "loggedInUser must not be blank.");

        String normalizedGameId = question.normalizedGameId();
        String sessionId = sessionIdFactory.forBoardGame(loggedInUser, normalizedGameId);
        var filterExpression = RetrievalMetadataFilters.boardGameFilterExpression(normalizedGameId);

        log.atInfo()
                .addKeyValue("documentType", DOCUMENT_TYPE)
                .addKeyValue("question", question)
                .addKeyValue("normalizedGameId", normalizedGameId)
                .addKeyValue("filterExpression", filterExpression)
                .addKeyValue("session-id", sessionId)
                .log("Asking question.");

        return generateAssistantResponse(question, filterExpression, sessionId);
    }

    private AssistantResponse generateAssistantResponse(
            BoardGameQuestion question, Filter.Expression filterExpression, String sessionId) {
        return chatClient
                .prompt()
                .system(systemPrompt)
                .user(question.question())
                .advisors(boardGameRagAdvisor)
                .advisors(spec ->
                        spec.param(
                                VectorStoreDocumentRetriever.FILTER_EXPRESSION, filterExpression))
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .entity(
                        AssistantResponse.class,
                        spec -> spec.validateSchema().useProviderStructuredOutput());
    }
}
