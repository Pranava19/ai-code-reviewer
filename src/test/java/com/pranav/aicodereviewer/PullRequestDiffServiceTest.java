package com.pranav.aicodereviewer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PullRequestDiffServiceTest {

    @Mock
    private GitHubClient gitHubClient;

    @Mock
    private ReviewService reviewService;

    @Mock
    private PrReviewRepository prReviewRepository;

    private PullRequestDiffService service;

    @BeforeEach
    void setUp() {
        service = new PullRequestDiffService(gitHubClient, reviewService, prReviewRepository);
    }

    @Test
    void firstDeliveryInsertsPendingThenCompletedAndPersistsComments() {
        WebhookController.PullRequestPayload payload =
                new WebhookController.PullRequestPayload("Pranava19/ai-code-reviewer", 2, "sha-abc", null);

        when(prReviewRepository.findByRepoFullNameAndPrNumberAndHeadSha("Pranava19/ai-code-reviewer", 2, "sha-abc"))
                .thenReturn(Optional.empty());
        when(prReviewRepository.saveAndFlush(any(PrReview.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prReviewRepository.save(any(PrReview.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gitHubClient.fetchDiff("Pranava19/ai-code-reviewer", 2)).thenReturn("diff --git a/A.java b/A.java");

        ReviewResult reviewResult = new ReviewResult(
                "Found resource leak.",
                List.of(new ReviewComment("src/Sample.java", 10, "high", "Close reader."))
        );
        when(reviewService.review("Pranava19/ai-code-reviewer", 2)).thenReturn(reviewResult);

        service.fetchAndLogDiff(payload);

        ArgumentCaptor<PrReview> savedCaptor = ArgumentCaptor.forClass(PrReview.class);
        verify(prReviewRepository, times(1)).saveAndFlush(any(PrReview.class));
        verify(prReviewRepository, times(1)).save(savedCaptor.capture());

        PrReview completed = savedCaptor.getValue();
        assertThat(completed.getStatus()).isEqualTo(ReviewStatus.COMPLETED);
        assertThat(completed.getSummary()).isEqualTo("Found resource leak.");
        assertThat(completed.getCommentCount()).isEqualTo(1);
        assertThat(completed.getComments()).hasSize(1);
        assertThat(completed.getComments().get(0).getPath()).isEqualTo("src/Sample.java");
        assertThat(completed.getComments().get(0).getLineNumber()).isEqualTo(10);

        verify(gitHubClient).postReview("Pranava19/ai-code-reviewer", 2, "sha-abc", reviewResult);
    }

    @Test
    void duplicateCompletedReviewSkipsGeminiAndGitHubCalls() {
        WebhookController.PullRequestPayload payload =
                new WebhookController.PullRequestPayload("Pranava19/ai-code-reviewer", 2, "sha-done", null);

        PrReview existing = new PrReview("Pranava19/ai-code-reviewer", 2, "sha-done", ReviewStatus.COMPLETED);
        when(prReviewRepository.findByRepoFullNameAndPrNumberAndHeadSha("Pranava19/ai-code-reviewer", 2, "sha-done"))
                .thenReturn(Optional.of(existing));

        service.fetchAndLogDiff(payload);

        verifyNoInteractions(gitHubClient, reviewService);
    }

    @Test
    void exceptionDuringReviewMarksRecordFailed() {
        WebhookController.PullRequestPayload payload =
                new WebhookController.PullRequestPayload("Pranava19/ai-code-reviewer", 2, "sha-fail", null);

        when(prReviewRepository.findByRepoFullNameAndPrNumberAndHeadSha("Pranava19/ai-code-reviewer", 2, "sha-fail"))
                .thenReturn(Optional.empty());
        when(prReviewRepository.saveAndFlush(any(PrReview.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prReviewRepository.save(any(PrReview.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gitHubClient.fetchDiff("Pranava19/ai-code-reviewer", 2)).thenReturn("diff");
        when(reviewService.review("Pranava19/ai-code-reviewer", 2))
                .thenThrow(new RuntimeException("Gemini unavailable"));

        service.fetchAndLogDiff(payload);

        ArgumentCaptor<PrReview> savedCaptor = ArgumentCaptor.forClass(PrReview.class);
        verify(prReviewRepository).save(savedCaptor.capture());

        PrReview failed = savedCaptor.getValue();
        assertThat(failed.getStatus()).isEqualTo(ReviewStatus.FAILED);
        assertThat(failed.getErrorMessage()).isEqualTo("Gemini unavailable");
    }
}
