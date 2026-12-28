package com.pranav.aicodereviewer;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Fetches pull request diffs, runs LLM reviews with database-backed deduplication,
 * persists history, and posts reviews back to GitHub asynchronously.
 */
@Slf4j
@Service
public class PullRequestDiffService {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;

    private final GitHubClient gitHubClient;
    private final ReviewService reviewService;
    private final PrReviewRepository prReviewRepository;

    public PullRequestDiffService(
            GitHubClient gitHubClient,
            ReviewService reviewService,
            PrReviewRepository prReviewRepository
    ) {
        this.gitHubClient = gitHubClient;
        this.reviewService = reviewService;
        this.prReviewRepository = prReviewRepository;
    }

    @Async
    public void fetchAndLogDiff(WebhookController.PullRequestPayload payload) {
        PrReview reviewRecord = claimReview(payload);
        if (reviewRecord == null) {
            return;
        }

        try {
            String diff = gitHubClient.fetchDiff(payload.repoFullName(), payload.prNumber());
            int length = diff != null ? diff.length() : 0;
            log.info("Fetched diff for {}#{}: length={} chars", payload.repoFullName(), payload.prNumber(), length);

            ReviewResult review = reviewService.review(payload.repoFullName(), payload.prNumber());
            List<ReviewComment> comments = review.comments() != null ? review.comments() : List.of();
            int commentCount = comments.size();

            log.info("Review summary for {}#{}: {}", payload.repoFullName(), payload.prNumber(), review.summary());
            for (ReviewComment comment : comments) {
                log.info("{}:{} [{}] {}", comment.path(), comment.line(), comment.severity(), comment.body());
            }

            boolean hasSummary = review.summary() != null && !review.summary().isBlank();
            boolean hasComments = commentCount > 0;
            if (hasSummary || hasComments) {
                gitHubClient.postReview(payload.repoFullName(), payload.prNumber(), payload.headSha(), review);
                log.info("Posted review to {}#{} with {} comment(s)",
                        payload.repoFullName(), payload.prNumber(), commentCount);
            }

            reviewRecord.setStatus(ReviewStatus.COMPLETED);
            reviewRecord.setSummary(review.summary());
            reviewRecord.setErrorMessage(null);
            reviewRecord.setCommentCount(commentCount);
            reviewRecord.clearComments();
            for (ReviewComment comment : comments) {
                reviewRecord.addComment(new PrReviewComment(
                        comment.path(),
                        comment.line(),
                        comment.severity(),
                        comment.body()
                ));
            }
            prReviewRepository.save(reviewRecord);
        } catch (Exception e) {
            log.error("Failed to fetch diff or review for {}#{}: {}",
                    payload.repoFullName(), payload.prNumber(), e.getMessage());
            markFailed(reviewRecord, e);
        }
    }

    private PrReview claimReview(WebhookController.PullRequestPayload payload) {
        Optional<PrReview> existingOpt = prReviewRepository.findByRepoFullNameAndPrNumberAndHeadSha(
                payload.repoFullName(), payload.prNumber(), payload.headSha());

        if (existingOpt.isPresent()) {
            PrReview existing = existingOpt.get();
            if (existing.getStatus() == ReviewStatus.COMPLETED || existing.getStatus() == ReviewStatus.PENDING) {
                log.info("Skipping duplicate review for {}#{} @ {}",
                        payload.repoFullName(), payload.prNumber(), payload.headSha());
                return null;
            }
            existing.setStatus(ReviewStatus.PENDING);
            existing.setErrorMessage(null);
            return prReviewRepository.saveAndFlush(existing);
        }

        PrReview created = new PrReview(
                payload.repoFullName(),
                payload.prNumber(),
                payload.headSha(),
                ReviewStatus.PENDING
        );
        try {
            return prReviewRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException e) {
            log.info("Skipping duplicate review for {}#{} @ {} (concurrent insert)",
                    payload.repoFullName(), payload.prNumber(), payload.headSha());
            return null;
        }
    }

    private void markFailed(PrReview reviewRecord, Exception e) {
        try {
            reviewRecord.setStatus(ReviewStatus.FAILED);
            reviewRecord.setErrorMessage(truncate(e.getMessage()));
            prReviewRepository.save(reviewRecord);
        } catch (Exception saveException) {
            log.error("Failed to mark review record as FAILED: {}", saveException.getMessage());
        }
    }

    private String truncate(String message) {
        if (message == null) {
            return "Unknown error";
        }
        return message.length() > MAX_ERROR_MESSAGE_LENGTH
                ? message.substring(0, MAX_ERROR_MESSAGE_LENGTH)
                : message;
    }
}
