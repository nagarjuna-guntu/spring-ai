package com.rag.decision.modular.config.rag;

import org.springframework.core.io.Resource;
import org.springframework.util.Assert;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

final class PromptResources {

    private PromptResources() {}

    public static String read(Resource resource) {
        Assert.notNull(resource, "Prompt resource must not be null");
        Assert.isTrue(
                resource.exists(),
                () -> "Prompt resource [%s] does not exist: ".formatted(resource.getDescription()));
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8).strip();
        } catch (IOException exception) {
            throw new UncheckedIOException(
                    "Failed to read prompt resource: [%s] ".formatted(resource.getDescription()),
                    exception);
        }
    }
}
