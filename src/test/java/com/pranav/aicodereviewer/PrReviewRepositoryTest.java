package com.pranav.aicodereviewer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class PrReviewRepositoryTest {

    @Autowired
    private PrReviewRepository prReviewRepository;

    @Test
    void persistsAndQueriesReviewsWithComments() {
        PrReview review = new PrReview("Pranava19/ai-code-reviewer", 2, "sha-1", ReviewStatus.COMPLETED);
        review.setSummary("Resource leak found");
        review.setCommentCount(1);
        review.addComment(new PrReviewComment(
                "src/Sample.java", 10, "high", "Close BufferedReader"));

        prReviewRepository.saveAndFlush(review);

        Optional<PrReview> found = prReviewRepository.findByRepoFullNameAndPrNumberAndHeadSha(
                "Pranava19/ai-code-reviewer", 2, "sha-1");
        assertThat(found).isPresent();
        assertThat(found.get().getStatus()).isEqualTo(ReviewStatus.COMPLETED);
        assertThat(found.get().getSummary()).isEqualTo("Resource leak found");
        assertThat(found.get().getComments()).hasSize(1);
        assertThat(found.get().getComments().get(0).getPath()).isEqualTo("src/Sample.java");
        assertThat(found.get().getComments().get(0).getLineNumber()).isEqualTo(10);

        List<PrReview> byRepo = prReviewRepository.findByRepoFullNameOrderByCreatedAtDesc("Pranava19/ai-code-reviewer");
        assertThat(byRepo).hasSize(1);

        List<PrReview> byRepoAndPr = prReviewRepository.findByRepoFullNameAndPrNumberOrderByCreatedAtDesc(
                "Pranava19/ai-code-reviewer", 2);
        assertThat(byRepoAndPr).hasSize(1);
    }

    @Test
    void enforcesUniqueConstraintOnRepoPrAndSha() {
        prReviewRepository.saveAndFlush(new PrReview("Pranava19/ai-code-reviewer", 2, "sha-dup", ReviewStatus.COMPLETED));

        PrReview duplicate = new PrReview("Pranava19/ai-code-reviewer", 2, "sha-dup", ReviewStatus.PENDING);
        assertThatThrownBy(() -> prReviewRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
