package com.rag.decision.modular.config.springdocs;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.util.Assert;

import java.util.Objects;

@Slf4j
public class SpringDocHydeQueryTransformer implements QueryTransformer {

    private final ChatClient chatClient;
    private final PromptTemplate promptTemplate;

    public SpringDocHydeQueryTransformer(
            ChatClient.Builder chatClientBuilder, PromptTemplate promptTemplate) {
        this.chatClient =
                Objects.requireNonNull(chatClientBuilder, "chatClientBuilder must not be null.")
                        .build();
        this.promptTemplate =
                Objects.requireNonNull(promptTemplate, "promptTemplate must not be null.");
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public @NonNull Query transform(@NonNull Query query) {
        Assert.notNull(query, "query must not be null.");
        Assert.hasText(query.text(), "query text must not be empty.");

        log.atDebug()
                .addKeyValue("documentType", "Spring_Boot_docs")
                .addKeyValue("originalQuery", query.text())
                .log("Transforming query with HyDE.");

        String hypotheticalDocumentPassage = requestHypotheticalDocumentPassage(query);
        Assert.hasText(
                hypotheticalDocumentPassage,
                "The model did not generate hypothetical document passage.");
        String strippedExcerpt = hypotheticalDocumentPassage.strip();

        log.atDebug()
                .addKeyValue("documentType", "Spring_Boot_docs")
                .addKeyValue("hydeExcerpt", strippedExcerpt)
                .log("Generated HyDE excerpt.");

        return query.mutate().text(strippedExcerpt).build();
    }

    private @Nullable String requestHypotheticalDocumentPassage(@NonNull Query query) {
        return this.chatClient
                .prompt()
                .user(user ->
                        user.text(this.promptTemplate.getTemplate()).param("query", query.text()))
                .call()
                .content();
    }

    public static final class Builder {
        private ChatClient.Builder chatClientBuilder;
        private PromptTemplate promptTemplate;

        public Builder chatClientBuilder(ChatClient.Builder chatClientBuilder) {
            this.chatClientBuilder = chatClientBuilder;
            return this;
        }

        public Builder promptTemplate(PromptTemplate promptTemplate) {
            this.promptTemplate = promptTemplate;
            return this;
        }

        public SpringDocHydeQueryTransformer build() {
            return new SpringDocHydeQueryTransformer(this.chatClientBuilder, this.promptTemplate);
        }
    }
}
