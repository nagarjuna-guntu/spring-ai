package com.rag.decision.modular.config.springdocs;

import com.rag.decision.modular.config.common.FirstSeenDocumentJoiner;
import com.rag.decision.modular.config.common.HybridDocumentRetriever;
import com.rag.decision.modular.config.common.HydeQueryExpander;
import com.rag.decision.modular.config.common.LlmRelevanceReranker;
import com.rag.decision.modular.config.lucene.LuceneFilterQueryMapper;
import com.rag.decision.modular.config.rag.SpringDocsRagProperties;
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
import org.springframework.ai.rag.preretrieval.query.expansion.QueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.join.DocumentJoiner;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class SpringDocsRagAdvisorConfig {

    private final SpringDocsRagProperties ragProps;

    public SpringDocsRagAdvisorConfig(SpringDocsRagProperties ragProps) {
        this.ragProps = ragProps;
    }

    @Bean("springDocRagAdvisor")
    public Advisor springDocRagAdvisor(
            @Qualifier("springDocsQueryExpander") QueryExpander queryExpander,
            @Qualifier("springDocsHybridRetriever") DocumentRetriever documentRetriever,
            @Qualifier("springDocsDecisionFilter") DocumentPostProcessor decisionFilter,
            @Qualifier("springDocsDecisionReranker") DocumentPostProcessor decisionReranker,
            @Qualifier("springDocsFirstSeenDocumentJoiner") DocumentJoiner documentJoiner) {
        return RetrievalAugmentationAdvisor.builder()
                .queryExpander(queryExpander)
                .documentRetriever(documentRetriever)
                .documentPostProcessors(decisionFilter, decisionReranker)
                .documentJoiner(documentJoiner)
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .build();
    }

    @Bean("springDocsCompressionQueryTransformer")
    public QueryTransformer springDocsCompressionQueryTransformer(ChatModel chatModel) {
        return CompressionQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
    }

    @Bean("springDocHydeQueryTransformer")
    public QueryTransformer springDocHydeQueryTransformer(
            ChatModel chatModel, @Qualifier("springDocsHydePrompt") PromptTemplate promptTemplate) {
        return SpringDocHydeQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .promptTemplate(promptTemplate)
                .build();
    }

    @Bean("springDocsQueryExpander")
    public QueryExpander springDocsQueryExpander(
            @Qualifier("springDocHydeQueryTransformer") QueryTransformer queryTransformer) {
        var expansionProps = ragProps.expansion();
        return HydeQueryExpander.builder()
                .hydeQueryTransformer(queryTransformer)
                .includeOriginalQuery(expansionProps.includeOriginal())
                .build();
    }

    @Bean("springDocsHybridRetriever")
    public DocumentRetriever springDocsHybridRetriever(
            @Qualifier("springDocsVectorStore") VectorStore vectorStore,
            @Qualifier("springDocsLuceneSearch") LuceneSearchService luceneSearch,
            LuceneFilterQueryMapper filterQueryMapper) {
        var retrieverProps = ragProps.retrieval();
        return new HybridDocumentRetriever(
                vectorStore,
                luceneSearch,
                filterQueryMapper,
                retrieverProps.searchTopK(),
                retrieverProps.fusionTopK());
    }

    @Bean("springDocsDecisionFilter")
    public DocumentPostProcessor springDocsDecisionFilter(DecisionModel decisionModel) {
        var filterProps = ragProps.decisionFilter();
        return DecisionDocumentFilter.builder(decisionModel)
                .policy(filterProps.toDecisionPolicy())
                .concurrency(filterProps.concurrencyLimit())
                .virtualThreads(filterProps.enableVirtualThreads())
                .timeout(Duration.ofMinutes(filterProps.timeout()))
                .build();
    }

    @Bean("springDocsDecisionReranker")
    public DocumentPostProcessor springDocsDecisionReranker(DecisionModel decisionModel) {
        var rerankerProps = ragProps.decisionReranker();
        return DecisionDocumentReranker.builder(decisionModel)
                .minimumScore(rerankerProps.minimumScore())
                .topK(rerankerProps.topK())
                .concurrency(rerankerProps.concurrencyLimit())
                .virtualThreads(rerankerProps.enableVirtualThreads())
                .timeout(Duration.ofMinutes(rerankerProps.timeout()))
                .question(rerankerProps.toYesNoQuestion())
                .build();
    }

    @Bean("springDocsLlmReranker")
    public DocumentPostProcessor springDocsLlmReranker(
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

    @Bean(name = "springDocsFirstSeenDocumentJoiner")
    public DocumentJoiner springDocsFirstSeenDocumentJoiner() {
        return FirstSeenDocumentJoiner.builder().build();
    }
}
