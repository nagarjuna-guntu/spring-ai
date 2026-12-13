package com.rag.decision.modular.domain.springdocs;

import com.rag.decision.modular.config.rag.RetrievalMetadataFilters;
import com.rag.decision.modular.domain.common.AssistantSessionIdFactory;
import com.rag.decision.modular.web.common.AssistantResponse;
import com.rag.decision.modular.web.springdocs.SpringDocsQuestion;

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
public class SpringDocsService {

    private static final String DOCUMENT_TYPE = "SPRING_BOOT_DOC";
    private static final String SYSTEM_PROMPT =
            """
            You are a Spring Boot documentation assistant.

            Answer technical questions using only the retrieved
            Spring Boot documentation.

            Instructions:
            1. Understand the user's problem, even when described
               using informal or non-technical language.
            2. Identify relevant Spring Boot features and explain
               how they address the problem.
            3. Provide practical implementation guidance and
               configuration examples when the retrieved context
               supports them.
            4. Do not invent Spring Boot APIs, properties,
               annotations, or configuration.
            5. If the retrieved context does not contain enough
               information, clearly state that.
            6. Prefer explanations appropriate for a Java
               Spring Boot developer.
            """;

    private final ChatClient chatClient;
    private final Advisor springDocRagAdvisor;
    private final AssistantSessionIdFactory sessionIdFactory;

    public SpringDocsService(
            @Qualifier("chatClient") ChatClient chatClient,
            @Qualifier("springDocRagAdvisor") Advisor springDocRagAdvisor,
            AssistantSessionIdFactory sessionIdFactory) {
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient must not be null.");
        this.springDocRagAdvisor =
                Objects.requireNonNull(
                        springDocRagAdvisor, "springDocRagAdvisor must not be null.");
        this.sessionIdFactory =
                Objects.requireNonNull(sessionIdFactory, "sessionIdFactory must not be null.");
    }

    public AssistantResponse ask(SpringDocsQuestion question, String loggedInUser) {
        Assert.notNull(question, "question must not be null.");
        Assert.hasText(question.question(), "question text must not be empty.");
        Assert.hasText(loggedInUser, "loggedInUser must not be blank.");

        String sessionId = sessionIdFactory.forSpringDocs(loggedInUser);
        var filterExpression = RetrievalMetadataFilters.springDocsFilterExpression();

        log.atInfo()
                .addKeyValue("documentType", DOCUMENT_TYPE)
                .addKeyValue("question", question)
                .addKeyValue("filterExpression", filterExpression)
                .addKeyValue("session-id", sessionId)
                .log("Asking question.");

        return generateAssistantResponse(question, filterExpression, sessionId);
    }

    private AssistantResponse generateAssistantResponse(
            SpringDocsQuestion question, Filter.Expression filterExpression, String sessionId) {
        return chatClient
                .prompt()
                .system(SYSTEM_PROMPT)
                .user(question.question())
                .advisors(springDocRagAdvisor)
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
