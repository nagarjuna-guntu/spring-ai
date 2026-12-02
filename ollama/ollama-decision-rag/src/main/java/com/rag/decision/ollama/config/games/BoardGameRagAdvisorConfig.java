package com.rag.decision.ollama.config.games;

import com.rag.decision.ollama.config.HybridDocumentRetriever;
import com.rag.decision.ollama.config.ReciprocalRankFusionPreservingDocumentJoiner;
import com.rag.decision.ollama.config.RerankingDocumentPostProcessor;
import com.rag.decision.ollama.config.lucene.LuceneFilterQueryMapper;
import com.rag.decision.ollama.domain.LuceneSearchService;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentFilter;
import org.springframework.ai.rag.postretrieval.document.DecisionDocumentReranker;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.Executors;

@Configuration
public class BoardGameRagAdvisorConfig {

    private static final YesNoQuestion gameRulesQuestion =
            YesNoQuestion.builder()
                    .text(
                            """
                            Does the `passage` state the exact rule, card effect, setup, scoring, turn actions,
                            or phase procedure needed  to answer the `query`?
                            Judge the specific game, phase, and rule condition, not merely similar game terms.
                            """)
                    .whenYes(
                            """
                            The passage explicitly defines the rule, setup count, mechanics, turn action, exception,
                            constraints, or scoring condition asked about in the query.
                            """)
                    .whenNo(
                            """
                            The passage is from a different game, describes a different phase of play,
                            or only mentions the game component without stating the rule.
                            """)
                    .build();

    @Bean("boardGameRagAdvisor")
    public Advisor boardGameRagAdvisor(
            @Qualifier("boardGameHydeQueryTransformer")
                    QueryTransformer boardGameHydeQueryTransformer,
            @Qualifier("boardGameHybridRetriever") DocumentRetriever boardGameHybridRetriever,
            @Qualifier("boardGameDecisionFilter") DocumentPostProcessor boardGameDecisionFilter,
            @Qualifier("boardGameDecisionReranker") DocumentPostProcessor boardGameDecisionReranker,
            @Qualifier("boardGameLlmReranker") DocumentPostProcessor boardGameLlmReranker,
            ReciprocalRankFusionPreservingDocumentJoiner documentJoiner) {
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(boardGameHydeQueryTransformer)
                .documentRetriever(boardGameHybridRetriever)
                .documentPostProcessors(
                        boardGameDecisionFilter, boardGameDecisionReranker, boardGameLlmReranker)
                .documentJoiner(documentJoiner)
                .build();
    }

    @Bean("boardGameHydeQueryTransformer")
    QueryTransformer boardGameHydeQueryTransformer(ChatModel chatModel) {
        return BoardGameHydeQueryTransformer.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .build();
    }

    @Bean("boardGameHybridRetriever")
    public DocumentRetriever boardGameHybridRetriever(
            @Qualifier("boardGameVectorStore") VectorStore boardGameVectorStore,
            @Qualifier("boardGameLuceneSearch") LuceneSearchService boardGameLuceneSearch,
            LuceneFilterQueryMapper filterQueryMapper) {

        return new HybridDocumentRetriever(
                boardGameVectorStore, boardGameLuceneSearch, filterQueryMapper, 8);
    }

    @Bean("boardGameDecisionFilter")
    public DocumentPostProcessor boardGameDecisionFilter(DecisionModel decisionModel) {
        return DecisionDocumentFilter.builder(decisionModel)
                .policy(new DecisionDocumentFilter.Policy(0.85, 0.85, 0.45, 0.55))
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    @Bean("boardGameDecisionReranker")
    public DocumentPostProcessor boardGameDecisionReranker(DecisionModel decisionModel) {
        return DecisionDocumentReranker.builder(decisionModel)
                .topK(6)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .timeout(Duration.ofMinutes(2))
                .question(gameRulesQuestion)
                .build();
    }

    @Bean("boardGameLlmReranker")
    public DocumentPostProcessor boardGameLlmReranker(ChatModel chatModel) {
        return RerankingDocumentPostProcessor.builder()
                .chatClientBuilder(ChatClient.builder(chatModel))
                .topK(3)
                .build();
    }
}
