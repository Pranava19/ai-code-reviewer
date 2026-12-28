package com.pranav.aicodereviewer;

import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Read-only REST endpoint for querying persisted pull request review history.
 */
@RestController
public class ReviewHistoryController {

    private final PrReviewRepository prReviewRepository;

    public ReviewHistoryController(PrReviewRepository prReviewRepository) {
        this.prReviewRepository = prReviewRepository;
    }

    public record ReviewCommentResponse(
            Long id,
            String path,
            int lineNumber,
            String severity,
            String body
    ) {
        static ReviewCommentResponse from(PrReviewComment comment) {
            return new ReviewCommentResponse(
                    comment.getId(),
                    comment.getPath(),
                    comment.getLineNumber(),
                    comment.getSeverity(),
                    comment.getBody()
            );
        }
    }

    public record ReviewHistoryResponse(
            Long id,
            String repoFullName,
            int prNumber,
            String headSha,
            String status,
            String summary,
            int commentCount,
            Instant createdAt,
            List<ReviewCommentResponse> comments
    ) {
        static ReviewHistoryResponse from(PrReview review) {
            List<ReviewCommentResponse> commentResponses = review.getComments().stream()
                    .map(ReviewCommentResponse::from)
                    .toList();
            return new ReviewHistoryResponse(
                    review.getId(),
                    review.getRepoFullName(),
                    review.getPrNumber(),
                    review.getHeadSha(),
                    review.getStatus().name(),
                    review.getSummary(),
                    review.getCommentCount(),
                    review.getCreatedAt(),
                    commentResponses
            );
        }
    }

    @GetMapping("/api/reviews")
    @Transactional(readOnly = true)
    public ResponseEntity<List<ReviewHistoryResponse>> getReviews(
            @RequestParam(name = "repo", required = false) String repo,
            @RequestParam(name = "pr", required = false) Integer pr
    ) {
        if (repo == null || repo.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        List<PrReview> reviews = pr != null
                ? prReviewRepository.findByRepoFullNameAndPrNumberOrderByCreatedAtDesc(repo, pr)
                : prReviewRepository.findByRepoFullNameOrderByCreatedAtDesc(repo);

        List<ReviewHistoryResponse> response = reviews.stream()
                .map(ReviewHistoryResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }
}
