package com.pranav.aicodereviewer;

/**
 * Single inline code review comment produced by the LLM.
 */
public record ReviewComment(
        String path,
        int line,
        String severity,
        String body
) {
}
