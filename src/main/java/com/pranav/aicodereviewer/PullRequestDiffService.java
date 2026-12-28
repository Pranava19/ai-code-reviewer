package com.pranav.aicodereviewer;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Fetches pull request diffs and runs LLM reviews asynchronously so webhook responses return immediately.
 */
@Slf4j
@Service
public class PullRequestDiffService {

    private final GitHubClient gitHubClient;
    private final ReviewService reviewService;

    public PullRequestDiffService(GitHubClient gitHubClient, ReviewService reviewService) {
        this.gitHubClient = gitHubClient;
        this.reviewService = reviewService;
    }

    @Async
    public void fetchAndLogDiff(WebhookController.PullRequestPayload payload) {
        try {
            String diff = gitHubClient.fetchDiff(payload.repoFullName(), payload.prNumber());
            int length = diff != null ? diff.length() : 0;
            log.info("Fetched diff for {}#{}: length={} chars", payload.repoFullName(), payload.prNumber(), length);

            ReviewResult review = reviewService.review(payload.repoFullName(), payload.prNumber());
            log.info("Review summary for {}#{}: {}", payload.repoFullName(), payload.prNumber(), review.summary());
            int commentCount = review.comments() != null ? review.comments().size() : 0;
            for (ReviewComment comment : (review.comments() != null ? review.comments() : java.util.List.<ReviewComment>of())) {
                log.info("{}:{} [{}] {}", comment.path(), comment.line(), comment.severity(), comment.body());
            }

            boolean hasSummary = review.summary() != null && !review.summary().isBlank();
            boolean hasComments = commentCount > 0;
            if (hasSummary || hasComments) {
                gitHubClient.postReview(payload.repoFullName(), payload.prNumber(), payload.headSha(), review);
                log.info("Posted review to {}#{} with {} comment(s)",
                        payload.repoFullName(), payload.prNumber(), commentCount);
            }
        } catch (Exception e) {
            log.error("Failed to fetch diff or review for {}#{}: {}",
                    payload.repoFullName(), payload.prNumber(), e.getMessage());
        }
    }
}
