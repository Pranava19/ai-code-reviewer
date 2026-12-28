package com.pranav.aicodereviewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Set;

/**
 * Receives and validates GitHub webhook events.
 */
@Slf4j
@RestController
public class WebhookController {

    private static final String PULL_REQUEST_EVENT = "pull_request";
    private static final Set<String> HANDLED_ACTIONS = Set.of("opened", "synchronize", "reopened");

    private final SignatureVerifier signatureVerifier;
    private final ObjectMapper objectMapper;
    private final PullRequestDiffService pullRequestDiffService;

    public WebhookController(
            SignatureVerifier signatureVerifier,
            ObjectMapper objectMapper,
            PullRequestDiffService pullRequestDiffService
    ) {
        this.signatureVerifier = signatureVerifier;
        this.objectMapper = objectMapper;
        this.pullRequestDiffService = pullRequestDiffService;
    }

    /**
     * Parsed subset of a GitHub {@code pull_request} webhook payload.
     */
    public record PullRequestPayload(
            String repoFullName,
            int prNumber,
            String headSha,
            Long installationId
    ) {
    }

    @PostMapping("/webhook/github")
    public ResponseEntity<Void> handleGitHubWebhook(
            @RequestHeader(value = "X-GitHub-Event", required = false) String event,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            @RequestBody byte[] rawBody
    ) throws IOException {
        if (!signatureVerifier.isValid(rawBody, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (!PULL_REQUEST_EVENT.equals(event)) {
            return ResponseEntity.ok().build();
        }

        JsonNode root = objectMapper.readTree(rawBody);
        String action = root.path("action").asText("");
        if (!HANDLED_ACTIONS.contains(action)) {
            return ResponseEntity.ok().build();
        }

        JsonNode pullRequest = root.path("pull_request");
        String repoFullName = root.path("repository").path("full_name").asText();
        int prNumber = pullRequest.path("number").asInt();
        String headSha = pullRequest.path("head").path("sha").asText();
        Long installationId = root.path("installation").hasNonNull("id")
                ? root.path("installation").path("id").asLong()
                : null;

        PullRequestPayload payload = new PullRequestPayload(repoFullName, prNumber, headSha, installationId);
        log.info("Received pull_request webhook (action={}): {}", action, payload);

        pullRequestDiffService.fetchAndLogDiff(payload);

        return ResponseEntity.accepted().build();
    }
}
