package com.rag.jev.modular.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientBuilderCustomizer;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.VectorStoreChatMemoryAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentFilter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentReranker;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;

@Configuration
public class AIConfig {

    /**
     * 1. The primary ChatClient bean. Spring automatically applies all ChatClientBuilderCustomizer
     * beans registered below to the 'chatClientBuilder' before it arrives here.
     */
    @Bean
    ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }

    @Bean
    ChatClientBuilderCustomizer addSessionMemory(SessionService sessionService) {
        return builder -> builder.defaultAdvisors(SessionAdvisors.builder(sessionService).build());
    }

    @Bean
    SessionRepository sessionRepository() {
        return InMemorySessionRepository.builder().build();
    }

    @Bean
    ChatClientBuilderCustomizer addRagAdvisor(
            RetrievalAugmentationAdvisor retrievalAugmentationAdvisor) {
        return builder -> builder.defaultAdvisors(retrievalAugmentationAdvisor);
    }

    @Bean
    ChatClientBuilderCustomizer addLogger() {
        return builder -> builder.defaultAdvisors(SimpleLoggerAdvisor.builder().build());
    }

    @Bean
    public RetrievalAugmentationAdvisor retrievalAugmentationAdvisor(
            VectorStoreDocumentRetriever vectorStoreDocumentRetriever,
            RewriteQueryTransformer rewriteQueryTransformer,
            MultiQueryExpander multiQueryExpander,
            DecisionModel decisionModel,
            TaskExecutor taskExecutor) {
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewriteQueryTransformer)
                .queryExpander(multiQueryExpander)
                .documentRetriever(vectorStoreDocumentRetriever)
                .documentPostProcessors(
                        DecisionDocumentFilter.builder(decisionModel).build(),
                        DecisionDocumentReranker.builder(decisionModel).topK(2).build())
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .taskExecutor(taskExecutor)
                .build();
    }

    @Bean
    RewriteQueryTransformer rewriteQueryTransformer(ChatModel chatModel) {
        return RewriteQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
    }

    @Bean
    MultiQueryExpander multiQueryExpander(ChatModel chatModel) {
        return MultiQueryExpander.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .numberOfQueries(3)
                .includeOriginal(true)
                .build();
    }

    @Bean
    VectorStoreDocumentRetriever vectorStoreDocumentRetriever(
            @Qualifier("gameRulesVectorStore") VectorStore vectorStore) {
        return VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .similarityThreshold(0.5)
                .topK(4)
                .build();
    }
}
