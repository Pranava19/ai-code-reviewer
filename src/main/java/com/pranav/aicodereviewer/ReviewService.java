package com.pranav.aicodereviewer;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds annotated PR diffs, requests a structured review from an {@link LlmClient},
 * and filters comments to valid added lines.
 */
@Slf4j
@Service
public class ReviewService {

    static final String SYSTEM_PROMPT = """
            You are a senior Java/Spring reviewer. Report only real issues: bugs, security problems, concurrency, error handling, resource leaks, performance, clear maintainability problems. No style nitpicks, no praise, no restating the code. Comment only on lines that appear with a number in the input. At most 10 comments, ordered by severity. If the diff is fine, return an empty comments list and a one-line summary.""";

    private static final Pattern HUNK_HEADER_PATTERN = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@");

    private static final Set<String> LOCKFILES = Set.of(
            "package-lock.json",
            "yarn.lock",
            "pnpm-lock.yaml",
            "composer.lock",
            "cargo.lock",
            "poetry.lock",
            "gemfile.lock"
    );

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".bmp", ".tiff"
    );

    private final GitHubClient gitHubClient;
    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;
    private final int maxChars;

    public ReviewService(
            GitHubClient gitHubClient,
            LlmClient llmClient,
            ObjectMapper objectMapper,
            @Value("${review.max-chars:60000}") int maxChars
    ) {
        this.gitHubClient = gitHubClient;
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
        this.maxChars = maxChars;
    }

    public ReviewResult review(String repo, int prNumber) {
        List<ChangedFile> files = gitHubClient.listFiles(repo, prNumber);

        List<String> skippedFiles = new ArrayList<>();
        Map<String, Set<Integer>> addedLinesByPath = new HashMap<>();
        List<AnnotatedFile> annotatedFiles = new ArrayList<>();

        for (ChangedFile file : files) {
            if (shouldSkip(file)) {
                skippedFiles.add(file.filename());
                continue;
            }
            AnnotatedPatch annotated = annotatePatch(file.patch());
            addedLinesByPath.put(file.filename(), annotated.addedLines());
            annotatedFiles.add(new AnnotatedFile(file.filename(), annotated.text()));
        }

        if (annotatedFiles.isEmpty()) {
            return ReviewResult.empty();
        }

        String userPrompt = buildUserPrompt(annotatedFiles, skippedFiles);
        String rawJson = llmClient.generateJson(SYSTEM_PROMPT, userPrompt);

        return parseAndFilter(rawJson, addedLinesByPath);
    }

    boolean shouldSkip(ChangedFile file) {
        if (file == null || file.filename() == null || file.patch() == null || file.patch().isBlank()) {
            return true;
        }
        String normalizedPath = file.filename().replace('\\', '/').toLowerCase(Locale.ROOT);

        if (normalizedPath.startsWith("target/") || normalizedPath.contains("/target/")
                || normalizedPath.startsWith("node_modules/") || normalizedPath.contains("/node_modules/")) {
            return true;
        }

        int lastSlash = normalizedPath.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? normalizedPath.substring(lastSlash + 1) : normalizedPath;

        if (LOCKFILES.contains(fileName)) {
            return true;
        }

        if (fileName.endsWith(".min.js") || fileName.endsWith(".min.css")) {
            return true;
        }

        for (String ext : IMAGE_EXTENSIONS) {
            if (fileName.endsWith(ext)) {
                return true;
            }
        }

        return false;
    }

    AnnotatedPatch annotatePatch(String patch) {
        StringBuilder sb = new StringBuilder();
        Set<Integer> addedLines = new HashSet<>();
        String[] lines = patch.split("\\r?\\n");
        int newLine = -1;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (i > 0) {
                sb.append('\n');
            }

            Matcher matcher = HUNK_HEADER_PATTERN.matcher(line);
            if (matcher.find()) {
                newLine = Integer.parseInt(matcher.group(1));
                sb.append(line);
            } else if (newLine >= 0 && line.startsWith("+")) {
                sb.append(newLine).append(": ").append(line);
                addedLines.add(newLine);
                newLine++;
            } else if (newLine >= 0 && line.startsWith("-")) {
                sb.append(line);
            } else if (newLine >= 0 && line.startsWith(" ")) {
                sb.append(newLine).append(": ").append(line);
                newLine++;
            } else {
                sb.append(line);
            }
        }

        return new AnnotatedPatch(sb.toString(), addedLines);
    }

    String buildUserPrompt(List<AnnotatedFile> annotatedFiles, List<String> skippedFiles) {
        List<String> allSkipped = new ArrayList<>(skippedFiles);
        StringBuilder diffSection = new StringBuilder();

        for (int i = 0; i < annotatedFiles.size(); i++) {
            AnnotatedFile file = annotatedFiles.get(i);
            String section = "=== File: " + file.path() + " ===\n" + file.annotatedPatch() + "\n\n";

            if (diffSection.length() + section.length() <= maxChars) {
                diffSection.append(section);
            } else {
                int remaining = maxChars - diffSection.length();
                if (remaining > 0 && diffSection.isEmpty()) {
                    diffSection.append(section, 0, Math.min(section.length(), remaining));
                    allSkipped.add(file.path() + " (truncated)");
                } else {
                    allSkipped.add(file.path() + " (truncated)");
                }
                for (int j = i + 1; j < annotatedFiles.size(); j++) {
                    allSkipped.add(annotatedFiles.get(j).path() + " (truncated)");
                }
                break;
            }
        }

        if (allSkipped.isEmpty()) {
            return diffSection.toString();
        }

        String skippedNote = "Skipped files: " + String.join(", ", allSkipped) + "\n\n";
        if (skippedNote.length() >= maxChars) {
            return skippedNote.substring(0, Math.max(0, maxChars));
        }

        int allowedDiffChars = maxChars - skippedNote.length();
        String diffText = diffSection.length() > allowedDiffChars
                ? diffSection.substring(0, allowedDiffChars)
                : diffSection.toString();

        return skippedNote + diffText;
    }

    private ReviewResult parseAndFilter(String rawJson, Map<String, Set<Integer>> addedLinesByPath) {
        if (rawJson == null || rawJson.isBlank()) {
            log.warn("LLM returned an empty review payload");
            return ReviewResult.empty();
        }

        ReviewResult parsed;
        try {
            parsed = objectMapper.readValue(rawJson, ReviewResult.class);
        } catch (Exception e) {
            log.warn("Failed to parse LLM review JSON: {}", e.getMessage());
            return ReviewResult.empty();
        }

        if (parsed == null) {
            log.warn("Parsed LLM review result was null");
            return ReviewResult.empty();
        }

        String summary = parsed.summary() != null ? parsed.summary() : "";
        List<ReviewComment> validComments = new ArrayList<>();
        if (parsed.comments() != null) {
            for (ReviewComment comment : parsed.comments()) {
                if (comment == null || comment.path() == null) {
                    continue;
                }
                Set<Integer> addedLines = addedLinesByPath.getOrDefault(comment.path(), Set.of());
                if (addedLines.contains(comment.line())) {
                    validComments.add(comment);
                } else {
                    log.debug("Dropping review comment on non-added line {}:{}", comment.path(), comment.line());
                }
            }
        }

        return new ReviewResult(summary, validComments);
    }

    record AnnotatedPatch(String text, Set<Integer> addedLines) {
    }

    record AnnotatedFile(String path, String annotatedPatch) {
    }
}
