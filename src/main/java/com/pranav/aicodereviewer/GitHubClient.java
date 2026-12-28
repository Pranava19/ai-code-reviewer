package com.pranav.aicodereviewer;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client for fetching pull request diffs/files and posting reviews via the GitHub REST API.
 */
@Slf4j
@Component
public class GitHubClient {

    static final String GITHUB_API_BASE_URL = "https://api.github.com";
    private static final String GITHUB_API_VERSION = "2022-11-28";
    private static final String GITHUB_JSON_MEDIA_TYPE = "application/vnd.github+json";
    private static final String DIFF_MEDIA_TYPE = "application/vnd.github.v3.diff";
    private static final Pattern NEXT_LINK_PATTERN = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");
    private static final ParameterizedTypeReference<List<ChangedFile>> CHANGED_FILE_LIST_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;

    public GitHubClient(RestClient.Builder restClientBuilder, @Value("${github.token:}") String token) {
        RestClient.Builder configured = restClientBuilder
                .baseUrl(GITHUB_API_BASE_URL)
                .defaultHeader("X-GitHub-Api-Version", GITHUB_API_VERSION);

        if (token != null && !token.isBlank()) {
            configured.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }

        this.restClient = configured.build();
    }

    /**
     * Fetches the raw unified diff for a pull request.
     *
     * @param repoFullName repository in {@code owner/repo} format
     * @param prNumber     pull request number
     * @return raw diff text
     */
    public String fetchDiff(String repoFullName, int prNumber) {
        String[] parts = splitRepoFullName(repoFullName);
        return restClient.get()
                .uri("/repos/{owner}/{repo}/pulls/{number}", parts[0], parts[1], prNumber)
                .header(HttpHeaders.ACCEPT, DIFF_MEDIA_TYPE)
                .retrieve()
                .body(String.class);
    }

    /**
     * Lists all changed files for a pull request, following {@code Link} header pagination.
     *
     * @param repoFullName repository in {@code owner/repo} format
     * @param prNumber     pull request number
     * @return list of changed files across all pages
     */
    public List<ChangedFile> listFiles(String repoFullName, int prNumber) {
        String[] parts = splitRepoFullName(repoFullName);
        URI nextUri = UriComponentsBuilder.fromUriString(GITHUB_API_BASE_URL)
                .path("/repos/{owner}/{repo}/pulls/{number}/files")
                .queryParam("per_page", 100)
                .buildAndExpand(parts[0], parts[1], prNumber)
                .toUri();

        List<ChangedFile> allFiles = new ArrayList<>();
        while (nextUri != null) {
            ResponseEntity<List<ChangedFile>> response = restClient.get()
                    .uri(nextUri)
                    .retrieve()
                    .toEntity(CHANGED_FILE_LIST_TYPE);

            if (response.getBody() != null) {
                allFiles.addAll(response.getBody());
            }

            nextUri = extractNextPageUri(response.getHeaders().getFirst(HttpHeaders.LINK));
        }

        return allFiles;
    }

    /**
     * Posts a pull request review with inline comments, falling back to a summary-only review
     * if GitHub rejects the inline comments with HTTP 422.
     *
     * @param repoFullName repository in {@code owner/repo} format
     * @param prNumber     pull request number
     * @param commitSha    head commit SHA being reviewed
     * @param result       review summary and comments
     */
    public void postReview(String repoFullName, int prNumber, String commitSha, ReviewResult result) {
        String[] parts = splitRepoFullName(repoFullName);
        List<ReviewComment> comments = result.comments() != null ? result.comments() : List.of();
        String summaryBody = formatSummaryBody(result.summary(), comments.isEmpty());

        List<Map<String, Object>> inlineComments = comments.stream()
                .map(c -> {
                    Map<String, Object> comment = new HashMap<>();
                    comment.put("path", c.path());
                    comment.put("line", c.line());
                    comment.put("side", "RIGHT");
                    comment.put("body", formatCommentBody(c));
                    return comment;
                })
                .toList();

        try {
            sendReviewRequest(parts, prNumber, commitSha, summaryBody, inlineComments);
        } catch (HttpClientErrorException.UnprocessableEntity e) {
            if (inlineComments.isEmpty()) {
                throw e;
            }
            log.warn("Inline review comments rejected with 422 for {}#{}; falling back to summary-only review",
                    repoFullName, prNumber);
            String fallbackBody = appendFindingsToBody(summaryBody, comments);
            sendReviewRequest(parts, prNumber, commitSha, fallbackBody, List.of());
        }
    }

    private void sendReviewRequest(
            String[] repoParts,
            int prNumber,
            String commitSha,
            String body,
            List<Map<String, Object>> comments
    ) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("commit_id", commitSha);
        requestBody.put("event", "COMMENT");
        requestBody.put("body", body);
        requestBody.put("comments", comments);

        restClient.post()
                .uri("/repos/{owner}/{repo}/pulls/{number}/reviews", repoParts[0], repoParts[1], prNumber)
                .header(HttpHeaders.ACCEPT, GITHUB_JSON_MEDIA_TYPE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .toBodilessEntity();
    }

    private String formatSummaryBody(String summary, boolean noComments) {
        String trimmed = summary != null ? summary.trim() : "";
        if (noComments) {
            return trimmed.isEmpty() ? "No issues found." : trimmed + "\n\nNo issues found.";
        }
        return trimmed.isEmpty() ? "AI Code Review" : trimmed;
    }

    private String formatCommentBody(ReviewComment comment) {
        String severity = comment.severity() != null ? comment.severity().toUpperCase(Locale.ROOT) : "INFO";
        return "**[" + severity + "]** " + comment.body();
    }

    private String appendFindingsToBody(String summaryBody, List<ReviewComment> comments) {
        StringBuilder sb = new StringBuilder(summaryBody);
        sb.append("\n\nFindings:");
        for (ReviewComment c : comments) {
            sb.append("\n- `").append(c.path()).append(':').append(c.line()).append("` ")
                    .append(formatCommentBody(c));
        }
        return sb.toString();
    }

    private String[] splitRepoFullName(String repoFullName) {
        if (repoFullName == null) {
            throw new IllegalArgumentException("Repository full name must not be null");
        }
        String[] parts = repoFullName.split("/", 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("Invalid repository full name: " + repoFullName);
        }
        return parts;
    }

    private URI extractNextPageUri(String linkHeader) {
        if (linkHeader == null || linkHeader.isBlank()) {
            return null;
        }
        Matcher matcher = NEXT_LINK_PATTERN.matcher(linkHeader);
        if (matcher.find()) {
            return URI.create(matcher.group(1));
        }
        return null;
    }
}
