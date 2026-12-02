package com.rag.ingestion.batch.springdocs;

import com.rag.ingestion.domain.file.FileMetadata;

import org.springframework.util.Assert;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

public record SpringBootDocFile(FileMetadata metadata, String framework, String version) {

    public static final String SOURCE_ID_PREFIX = "spring-boot:";
    public static final String META_SOURCE_FILE_PATH = "sourceFilePath";
    public static final String META_DOCUMENT_TYPE = "SPRING_BOOT_DOC";
    public static final String META_ABSOLUTE_PATH = "absolutePath";

    public SpringBootDocFile {
        Assert.notNull(metadata, "File Meta data can not be null");
        Assert.hasText(framework, "Framework must not be blank");
        Assert.hasText(version, "Version must not be blank");
    }

    public static SpringBootDocFile of(
            FileMetadata fileMetadata, String framework, String version) {
        return new SpringBootDocFile(fileMetadata, framework, version);
    }

    public Path path() {
        return metadata.absolutePath();
    }

    public String fileName() {
        return Path.of(metadata.relativePath()).getFileName().toString();
    }

    public String relativePath() {
        return metadata.relativePath();
    }

    public String sourceId() {
        return SOURCE_ID_PREFIX + relativePath().toLowerCase(Locale.ROOT);
    }

    public Map<String, Object> toBaseMetadata() {
        return Map.of(
                META_SOURCE_FILE_PATH,
                relativePath(),
                "framework",
                framework,
                "version",
                version,
                "fileName",
                fileName(),
                META_ABSOLUTE_PATH,
                path().toString(),
                "documentType",
                META_DOCUMENT_TYPE);
    }
}
