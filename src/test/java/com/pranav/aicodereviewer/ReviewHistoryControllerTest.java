package com.pranav.aicodereviewer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReviewHistoryController.class)
class ReviewHistoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PrReviewRepository prReviewRepository;

    @Test
    void returnsReviewsFilteredByRepo() throws Exception {
        PrReview review = new PrReview("Pranava19/ai-code-reviewer", 2, "sha-1", ReviewStatus.COMPLETED);
        review.setId(10L);
        review.setSummary("Resource leak.");
        review.setCommentCount(1);
        review.setCreatedAt(Instant.parse("2026-12-28T17:00:00Z"));
        PrReviewComment comment = new PrReviewComment("src/Sample.java", 10, "high", "Close reader.");
        comment.setId(100L);
        review.addComment(comment);

        when(prReviewRepository.findByRepoFullNameOrderByCreatedAtDesc("Pranava19/ai-code-reviewer"))
                .thenReturn(List.of(review));

        mockMvc.perform(get("/api/reviews").param("repo", "Pranava19/ai-code-reviewer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].repoFullName").value("Pranava19/ai-code-reviewer"))
                .andExpect(jsonPath("$[0].prNumber").value(2))
                .andExpect(jsonPath("$[0].headSha").value("sha-1"))
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].summary").value("Resource leak."))
                .andExpect(jsonPath("$[0].commentCount").value(1))
                .andExpect(jsonPath("$[0].comments[0].path").value("src/Sample.java"))
                .andExpect(jsonPath("$[0].comments[0].lineNumber").value(10))
                .andExpect(jsonPath("$[0].comments[0].severity").value("high"));
    }

    @Test
    void returnsReviewsFilteredByRepoAndPr() throws Exception {
        PrReview review = new PrReview("Pranava19/ai-code-reviewer", 5, "sha-5", ReviewStatus.COMPLETED);
        review.setId(20L);
        review.setSummary("Looks good.");
        review.setCommentCount(0);
        review.setCreatedAt(Instant.parse("2026-12-28T18:00:00Z"));

        when(prReviewRepository.findByRepoFullNameAndPrNumberOrderByCreatedAtDesc("Pranava19/ai-code-reviewer", 5))
                .thenReturn(List.of(review));

        mockMvc.perform(get("/api/reviews")
                        .param("repo", "Pranava19/ai-code-reviewer")
                        .param("pr", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(20))
                .andExpect(jsonPath("$[0].prNumber").value(5))
                .andExpect(jsonPath("$[0].comments").isEmpty());
    }

    @Test
    void returns400WhenRepoIsMissingOrBlank() throws Exception {
        mockMvc.perform(get("/api/reviews"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/reviews").param("repo", "   "))
                .andExpect(status().isBadRequest());
    }
}
