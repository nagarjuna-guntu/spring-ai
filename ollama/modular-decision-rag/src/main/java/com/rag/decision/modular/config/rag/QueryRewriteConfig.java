package com.rag.decision.modular.config.rag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;

public record QueryRewriteConfig(
        @NotNull Resource promptTemplate,
        @NotBlank @DefaultValue("hybrid vector store and Lucene keyword search index")
                String targetSearchSystem) {
    public PromptTemplate toPromptTemplate() {
        return new PromptTemplate(promptTemplate);
    }
}
