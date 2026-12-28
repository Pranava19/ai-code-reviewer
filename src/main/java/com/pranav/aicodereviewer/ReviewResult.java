package com.pranav.aicodereviewer;

import java.util.List;

/**
 * Structured output of an automated pull request code review.
 */
public record ReviewResult(
        String summary,
        List<ReviewComment> comments
) {
    public static ReviewResult empty() {
        return new ReviewResult("", List.of());
    }
}
