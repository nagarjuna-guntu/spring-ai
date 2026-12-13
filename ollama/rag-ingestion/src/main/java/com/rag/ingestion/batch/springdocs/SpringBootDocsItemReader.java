package com.rag.ingestion.batch.springdocs;

import com.rag.ingestion.config.springdocs.SpringBootDocsProperties;
import com.rag.ingestion.domain.common.IngestionDomain;
import com.rag.ingestion.domain.file.FileFingerprint;
import com.rag.ingestion.domain.file.FileMetadata;
import com.rag.ingestion.domain.file.FileMetadataService;
import com.rag.ingestion.domain.tracking.FileIngestionTrackingQueryService;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStreamException;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

@Component
@StepScope
@Slf4j
@NullMarked
public class SpringBootDocsItemReader implements ItemStreamReader<SpringBootDocFile> {

    private static final IngestionDomain SPRING_BOOT_DOCS_DOMAIN = IngestionDomain.SPRING_BOOT_DOCS;

    private final SpringBootDocsProperties springBootDocsProperties;
    private final FileMetadataService fileMetadataService;
    private final FileIngestionTrackingQueryService fileIngestionTrackingQueryService;

    private int currentIndex;
    private List<SpringBootDocFile> candidateFiles = Collections.emptyList();

    public SpringBootDocsItemReader(
            SpringBootDocsProperties springBootDocsProperties,
            FileMetadataService fileMetadataService,
            FileIngestionTrackingQueryService fileIngestionTrackingQueryService) {
        this.springBootDocsProperties = springBootDocsProperties;
        this.fileMetadataService = fileMetadataService;
        this.fileIngestionTrackingQueryService = fileIngestionTrackingQueryService;
    }

    private static boolean isNewOrModified(
            FileMetadata metadata, Set<FileFingerprint> completedFingerprints) {
        return !completedFingerprints.contains(FileFingerprint.from(metadata));
    }

    @Override
    public void open(ExecutionContext executionContext) {

        // Initialize the list of files and current index
        Path rootDirectory = resolveRootDirectory();

        try {
            // Discover only new or modified files in deterministic path order
            this.candidateFiles = discoverCandidateFiles(rootDirectory);
            this.currentIndex = 0;

            log.atInfo()
                    .addKeyValue("domain", SPRING_BOOT_DOCS_DOMAIN)
                    .addKeyValue("pendingFiles", candidateFiles.size())
                    .log("Initialized SpringBootDocsItemReader with new/modified files.");

        } catch (IOException exception) {
            throw new ItemStreamException(
                    "Unable to scan Spring Boot documentation directory: " + rootDirectory,
                    exception);
        }
    }

    @Override
    public void close() {
        this.candidateFiles = Collections.emptyList();
        this.currentIndex = 0;
    }

    @Override
    public @Nullable SpringBootDocFile read() {

        if (currentIndex >= candidateFiles.size()) {
            return null;
        }

        return candidateFiles.get(currentIndex++);
    }

    private Path resolveRootDirectory() {
        Path rootDirectory = springBootDocsProperties.rootDirectory().toAbsolutePath().normalize();

        if (!Files.isDirectory(rootDirectory)) {
            throw new ItemStreamException(
                    "Documentation directory does not exist: " + rootDirectory);
        }
        return rootDirectory;
    }

    private List<SpringBootDocFile> discoverCandidateFiles(Path rootDirectory) throws IOException {
        var completedFingerprints = findCompletedFileFingerprints();
        try (Stream<Path> paths = Files.walk(rootDirectory)) {
            return paths.filter(Files::isRegularFile)
                    .filter(this::isSupportedFile)
                    .map(file -> getFileMetadata(rootDirectory, file))
                    .filter(metadata -> isNewOrModified(metadata, completedFingerprints))
                    .sorted(Comparator.comparing(FileMetadata::relativePath))
                    .map(this::toSpringBootDocFile)
                    .toList();
        }
    }

    private FileMetadata getFileMetadata(Path rootDirectory, Path file) {
        return fileMetadataService.readFileMetadata(SPRING_BOOT_DOCS_DOMAIN, rootDirectory, file);
    }

    private SpringBootDocFile toSpringBootDocFile(FileMetadata metadata) {
        return SpringBootDocFile.of(
                metadata, springBootDocsProperties.framework(), springBootDocsProperties.version());
    }

    private boolean needsIngestion(FileMetadata fileMetadata) {
        return fileIngestionTrackingQueryService.needsIngestion(fileMetadata);
    }

    private Set<FileFingerprint> findCompletedFileFingerprints() {
        return fileIngestionTrackingQueryService.findCompletedFileFingerprints(
                SPRING_BOOT_DOCS_DOMAIN);
    }

    private boolean isSupportedFile(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);

        return name.endsWith(".pdf")
                || name.endsWith(".docx")
                || name.endsWith(".txt")
                || name.endsWith(".adoc");
    }
}
