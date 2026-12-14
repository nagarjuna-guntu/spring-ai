package com.rag.decision.modular.config.games;

import com.rag.decision.modular.config.common.FirstSeenDocumentJoiner;
import com.rag.decision.modular.config.common.HybridDocumentRetriever;
import com.rag.decision.modular.config.common.LlmRelevanceReranker;
import com.rag.decision.modular.config.lucene.LuceneFilterQueryMapper;
import com.rag.decision.modular.config.rag.BoardGameRagProperties;
import com.rag.decision.modular.domain.lucene.LuceneSearchService;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentFilter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentReranker;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.expansion.QueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.join.DocumentJoiner;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class BoardGameRagAdvisorConfig {

    private final BoardGameRagProperties ragProps;

    public BoardGameRagAdvisorConfig(BoardGameRagProperties ragProps) {
        this.ragProps = ragProps;
    }

    @Bean("boardGameRagAdvisor")
    public Advisor boardGameRagAdvisor(
            @Qualifier("boardGameRewriteQueryTransformer") QueryTransformer queryTransformer,
            @Qualifier("boardGameHybridRetriever") DocumentRetriever documentRetriever,
            @Qualifier("boardGameDecisionReranker") DocumentPostProcessor decisionReranker,
            @Qualifier("boardGameFirstSeenDocumentJoiner") DocumentJoiner documentJoiner) {
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(queryTransformer)
                .documentRetriever(documentRetriever)
                .documentPostProcessors(decisionReranker)
                .documentJoiner(documentJoiner)
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .build();
    }

    @Bean("boardGameHydeQueryTransformer")
    public QueryTransformer boardGameHydeQueryTransformer(
            ChatModel chatModel, @Qualifier("boardGameHydePrompt") PromptTemplate promptTemplate) {
        return BoardGameHydeQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .promptTemplate(promptTemplate)
                .build();
    }

    @Bean("boardGameRewriteQueryTransformer")
    public QueryTransformer boardGameRewriteQueryTransformer(ChatModel chatModel) {
        var queryRewriteProps = ragProps.queryRewrite();
        return RewriteQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .targetSearchSystem(queryRewriteProps.targetSearchSystem())
                .promptTemplate(queryRewriteProps.toPromptTemplate())
                .build();
    }

    @Bean("boardGameCompressionQueryTransformer")
    public QueryTransformer boardGameCompressionQueryTransformer(ChatModel chatModel) {
        return CompressionQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
    }

    @Bean("boardGameQueryExpander")
    public QueryExpander boardGameQueryExpander(ChatModel chatModel) {
        var expansionProps = ragProps.expansion();
        return MultiQueryExpander.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .numberOfQueries(expansionProps.numberOfQueries())
                .includeOriginal(expansionProps.includeOriginal())
                .build();
    }

    @Bean("boardGameHybridRetriever")
    public DocumentRetriever boardGameHybridRetriever(
            @Qualifier("boardGameVectorStore") VectorStore boardGameVectorStore,
            @Qualifier("boardGameLuceneSearch") LuceneSearchService boardGameLuceneSearch,
            LuceneFilterQueryMapper filterQueryMapper) {
        var retrievalProps = ragProps.retrieval();
        return new HybridDocumentRetriever(
                boardGameVectorStore,
                boardGameLuceneSearch,
                filterQueryMapper,
                retrievalProps.searchTopK(),
                retrievalProps.fusionTopK());
    }

    @Bean("boardGameDecisionFilter")
    public DocumentPostProcessor boardGameDecisionFilter(DecisionModel decisionModel) {
        var filterProps = ragProps.decisionFilter();
        return DecisionDocumentFilter.builder(decisionModel)
                .policy(filterProps.toDecisionPolicy())
                .concurrency(filterProps.concurrencyLimit())
                .virtualThreads(filterProps.enableVirtualThreads())
                .timeout(Duration.ofMinutes(filterProps.timeout()))
                .build();
    }

    @Bean("boardGameDecisionReranker")
    public DocumentPostProcessor boardGameDecisionReranker(DecisionModel decisionModel) {
        var rerankProps = ragProps.decisionReranker();
        return DecisionDocumentReranker.builder(decisionModel)
                .minimumScore(rerankProps.minimumScore())
                .topK(rerankProps.topK())
                .concurrency(rerankProps.concurrencyLimit())
                .virtualThreads(rerankProps.enableVirtualThreads())
                .timeout(Duration.ofMinutes(rerankProps.timeout()))
                .question(rerankProps.toYesNoQuestion())
                .build();
    }

    @Bean("boardGameLlmReranker")
    public DocumentPostProcessor boardGameLlmReranker(
            ChatModel chatModel,
            @Qualifier("llmRelevanceRerankerPrompt") PromptTemplate promptTemplate) {
        var llmRerankerProps = ragProps.llmReranker();
        return LlmRelevanceReranker.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .promptTemplate(promptTemplate)
                .topK(llmRerankerProps.topK())
                .minScore(llmRerankerProps.minimumScore())
                .build();
    }

    @Bean(name = "boardGameFirstSeenDocumentJoiner")
    public DocumentJoiner boardGameFirstSeenDocumentJoiner() {
        return FirstSeenDocumentJoiner.builder().build();
    }
}
