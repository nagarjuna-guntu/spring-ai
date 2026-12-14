package com.rag.decision.modular.config.prompts;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.core.io.Resource;
import org.springframework.util.Assert;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

public final class PromptResourceReader {

    private PromptResourceReader() {}

    public static String readRequiredPrompt(Resource resource) {
        Assert.notNull(resource, "Prompt resource must not be null");
        Assert.isTrue(
                resource.exists(),
                () -> "Prompt resource [%s] does not exist: ".formatted(resource.getDescription()));
        try {
            String prompt = resource.getContentAsString(StandardCharsets.UTF_8).strip();
            Assert.hasText(
                    prompt,
                    "Prompt resource [%s] must not be blank".formatted(resource.getDescription()));
            return prompt;
        } catch (IOException exception) {
            throw new UncheckedIOException(
                    "Failed to read prompt resource: [%s] ".formatted(resource.getDescription()),
                    exception);
        }
    }

    public static PromptTemplate readTemplate(Resource resource) {
        return new PromptTemplate(readRequiredPrompt(resource));
    }
}
