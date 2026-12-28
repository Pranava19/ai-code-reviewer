package com.pranav.aicodereviewer;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Subset of a file entry returned by the GitHub pull request files API.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChangedFile(
        String filename,
        String status,
        int additions,
        int deletions,
        String patch
) {
}
