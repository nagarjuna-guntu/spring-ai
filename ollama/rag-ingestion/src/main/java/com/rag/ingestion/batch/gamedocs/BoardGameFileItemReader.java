package com.rag.ingestion.batch.gamedocs;

import com.rag.ingestion.config.gamedocs.BoardGameDocsProperties;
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
public class BoardGameFileItemReader implements ItemStreamReader<BoardGameFile> {

    private static final IngestionDomain BOARD_GAMES_DOMAIN = IngestionDomain.BOARD_GAMES;

    private final BoardGameDocsProperties boardGameDocsProperties;
    private final FileMetadataService fileMetadataService;
    private final FileIngestionTrackingQueryService fileIngestionTrackingQueryService;

    private List<BoardGameFile> candidateFiles = Collections.emptyList();
    private int currentIndex;

    public BoardGameFileItemReader(
            BoardGameDocsProperties boardGameDocsProperties,
            FileMetadataService fileMetadataService,
            FileIngestionTrackingQueryService fileIngestionTrackingQueryService) {

        this.boardGameDocsProperties = boardGameDocsProperties;
        this.fileMetadataService = fileMetadataService;
        this.fileIngestionTrackingQueryService = fileIngestionTrackingQueryService;
    }

    /**
     * Checks whether a file on disk requires ingestion by comparing its current fingerprint (e.g.,
     * relative path + content hash/size/last-modified) against all fingerprints already recorded
     * with status {@code COMPLETED} in {@code file_ingestion_record}.
     *
     * <p>Returns {@code true} if the file is:
     *
     * <ul>
     *   <li>Brand new (never ingested before)
     *   <li>Modified on disk since its last {@code COMPLETED} ingestion (fingerprint changed)
     *   <li>Previously {@code FAILED} or {@code STOPPED} mid-run (not present in completed set)
     * </ul>
     */
    private static boolean isNewOrModified(
            FileMetadata metadata, Set<FileFingerprint> completedFingerprints) {
        return !completedFingerprints.contains(FileFingerprint.from(metadata));
    }

    @Override
    public void open(ExecutionContext executionContext) {
        // Initialize the list of files and current index
        Path rootDirectory = resolveRootDirectory();

        try {
            // Restart recovery is driven by persisted COMPLETED file fingerprints in the database
            // rather than an ExecutionContext file cursor, ensuring failed/stopped files and newly
            // added files are always picked up safely on restart.
            this.candidateFiles = discoverCandidateFiles(rootDirectory);
            this.currentIndex = 0;

            log.atInfo()
                    .addKeyValue("domain", BOARD_GAMES_DOMAIN)
                    .addKeyValue("rootDirectory", rootDirectory)
                    .addKeyValue("pendingFiles", candidateFiles.size())
                    .log("Initialized BoardGameFileItemReader with new/modified files.");

        } catch (IOException exception) {
            throw new ItemStreamException(
                    "Unable to scan Board Games documentation directory: " + rootDirectory,
                    exception);
        }
    }

    @Override
    public void close() {
        this.candidateFiles = Collections.emptyList();
        this.currentIndex = 0;
    }

    @Override
    public @Nullable BoardGameFile read() {
        if (currentIndex >= candidateFiles.size()) {
            return null;
        }
        return candidateFiles.get(currentIndex++);
    }

    /**
     * Walks the board games root directory and selects only files that have not yet completed
     * ingestion in their current state, sorted deterministically by relative path.
     */
    private List<BoardGameFile> discoverCandidateFiles(Path rootDirectory) throws IOException {

        var completedFingerprints = findCompletedFileFingerprints();
        try (Stream<Path> paths = Files.walk(rootDirectory)) {
            return paths.filter(Files::isRegularFile)
                    .filter(this::isSupportedFile)
                    .map(path -> getFileMetadata(rootDirectory, path))
                    .filter(metadata -> isNewOrModified(metadata, completedFingerprints))
                    .sorted(Comparator.comparing(FileMetadata::relativePath))
                    .map(this::toBoardGameFile)
                    .toList();
        }
    }

    private BoardGameFile toBoardGameFile(FileMetadata metadata) {
        Path absolutePath = metadata.absolutePath();
        String gameId = extractGameId(metadata.relativePath());
        String fileName = absolutePath.getFileName().toString();
        return BoardGameFile.of(metadata, gameId, fileName);
    }

    private String extractGameId(String relativePath) {
        Path path = Path.of(relativePath);
        if (path.getNameCount() < 2) {
            throw new ItemStreamException(
                    "Board game file must reside inside a game subfolder: " + relativePath);
        }
        return path.getName(0).toString();
    }

    private boolean needsIngestion(FileMetadata fileMetadata) {
        return fileIngestionTrackingQueryService.needsIngestion(fileMetadata);
    }

    // Load all COMPLETED file fingerprints for this domain in a single query to avoid N+1 DB
    // lookups while scanning the directory tree.
    private Set<FileFingerprint> findCompletedFileFingerprints() {
        return fileIngestionTrackingQueryService.findCompletedFileFingerprints(
                BOARD_GAMES_DOMAIN);
    }

    private FileMetadata getFileMetadata(Path rootDirectory, Path file) {
        return fileMetadataService.readFileMetadata(BOARD_GAMES_DOMAIN, rootDirectory, file);
    }

    private boolean isSupportedFile(Path path) {

        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".pdf") || name.endsWith(".docx") || name.endsWith(".txt");
    }

    private Path resolveRootDirectory() {
        Path rootDirectory = boardGameDocsProperties.inputDirectory().toAbsolutePath().normalize();

        if (!Files.isDirectory(rootDirectory)) {
            throw new ItemStreamException(
                    "Board Games Documentation directory does not exist: " + rootDirectory);
        }
        return rootDirectory;
    }
}
