package com.rag.ingestion.domain.file;

import com.rag.ingestion.domain.common.IngestionDomain;

import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
@NullMarked
public class FileMetadataService {

    public FileMetadata readFileMetadata(
            IngestionDomain ingestionDomain, Path rootDirectory, Path file) {

        Assert.notNull(ingestionDomain, "Ingestion domain must not be null");
        Assert.notNull(rootDirectory, "Root directory must not be null");
        Assert.notNull(file, "File path must not be null");

        Path normalizedAbsoluteRoot = rootDirectory.toAbsolutePath().normalize();
        Path normalizedAbsoluteFile = file.toAbsolutePath().normalize();

        Assert.isTrue(
                normalizedAbsoluteFile.startsWith(normalizedAbsoluteRoot),
                () ->
                        "File [%s] is outside the configured root directory [%s]"
                                .formatted(normalizedAbsoluteFile, normalizedAbsoluteRoot));
        try {
            BasicFileAttributes fileAttributes = readFileAttributes(normalizedAbsoluteFile);
            String relativePath = toRelativePath(normalizedAbsoluteRoot, normalizedAbsoluteFile);
            Instant lastModifiedTimeAt =
                    fileAttributes.lastModifiedTime().toInstant().truncatedTo(ChronoUnit.MICROS);

            return FileMetadata.of(
                    ingestionDomain,
                    relativePath,
                    lastModifiedTimeAt,
                    fileAttributes.size(),
                    normalizedAbsoluteFile);

        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read file metadata: " + file, exception);
        }
    }

    private BasicFileAttributes readFileAttributes(Path normalizedAbsoluteFile) throws IOException {
        BasicFileAttributes fileAttributes =
                Files.readAttributes(normalizedAbsoluteFile, BasicFileAttributes.class);
        Assert.isTrue(
                fileAttributes.isRegularFile(),
                () -> "[%s] is not a regular file.".formatted(normalizedAbsoluteFile));

        return fileAttributes;
    }

    private String toRelativePath(Path normalizedAbsoluteRoot, Path normalizedAbsoluteFile) {
        return normalizedAbsoluteRoot
                .relativize(normalizedAbsoluteFile)
                .toString()
                .replace("\\", "/");
    }
}
