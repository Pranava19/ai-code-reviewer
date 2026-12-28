package com.pranav.aicodereviewer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static GitHubClient fakeGitHubClient(List<ChangedFile> files) {
        return new GitHubClient(RestClient.builder(), "") {
            @Override
            public List<ChangedFile> listFiles(String repoFullName, int prNumber) {
                return files;
            }
        };
    }

    @Test
    void annotatesHunkLineNumbersCorrectly() {
        ReviewService service = new ReviewService(fakeGitHubClient(List.of()), (s, u) -> "", OBJECT_MAPPER, 60000);
        String patch = """
                @@ -10,4 +20,5 @@
                 contextLine();
                -removedLine();
                +addedLine1();
                +addedLine2();
                 trailingContext();
                """;

        ReviewService.AnnotatedPatch annotated = service.annotatePatch(patch);

        assertThat(annotated.text()).isEqualTo("""
                @@ -10,4 +20,5 @@
                20:  contextLine();
                -removedLine();
                21: +addedLine1();
                22: +addedLine2();
                23:  trailingContext();""");
        assertThat(annotated.addedLines()).containsExactlyInAnyOrder(21, 22);
    }

    @Test
    void skipsFilteredFilesAndKeepsPomXml() {
        AtomicReference<String> capturedPrompt = new AtomicReference<>();
        LlmClient fakeLlm = (sys, user) -> {
            capturedPrompt.set(user);
            return "{\"summary\":\"ok\",\"comments\":[]}";
        };

        List<ChangedFile> files = List.of(
                new ChangedFile("src/NoPatch.java", "modified", 0, 0, null),
                new ChangedFile("package-lock.json", "modified", 50, 10, "@@ -1 +1 @@\n+x"),
                new ChangedFile("frontend/yarn.lock", "modified", 5, 1, "@@ -1 +1 @@\n+y"),
                new ChangedFile("static/app.min.js", "added", 1, 0, "@@ -0,0 +1 @@\n+minified"),
                new ChangedFile("docs/logo.png", "added", 0, 0, "@@ -0,0 +1 @@\n+binary"),
                new ChangedFile("target/classes/App.class", "added", 0, 0, "@@ -0,0 +1 @@\n+bin"),
                new ChangedFile("node_modules/lib/index.js", "added", 1, 0, "@@ -0,0 +1 @@\n+js"),
                new ChangedFile("pom.xml", "modified", 1, 0, "@@ -1,1 +1,2 @@\n <project>\n+<dep/>")
        );

        ReviewService service = new ReviewService(fakeGitHubClient(files), fakeLlm, OBJECT_MAPPER, 60000);
        ReviewResult result = service.review("Pranava19/ai-code-reviewer", 1);

        assertThat(result.summary()).isEqualTo("ok");
        String prompt = capturedPrompt.get();
        assertThat(prompt).contains("=== File: pom.xml ===");
        assertThat(prompt).contains("Skipped files:");
        assertThat(prompt).contains("src/NoPatch.java", "package-lock.json", "yarn.lock", "app.min.js", "logo.png",
                "target/classes/App.class", "node_modules/lib/index.js");
        assertThat(prompt).doesNotContain("=== File: package-lock.json ===");
        assertThat(prompt).doesNotContain("=== File: target/classes/App.class ===");
    }

    @Test
    void truncatesPromptAtMaxCharsAndNotesSkippedFiles() {
        AtomicReference<String> capturedPrompt = new AtomicReference<>();
        LlmClient fakeLlm = (sys, user) -> {
            capturedPrompt.set(user);
            return "{\"summary\":\"truncated\",\"comments\":[]}";
        };

        String bigPatch = "@@ -1,1 +1,1 @@\n+" + "a".repeat(200);
        List<ChangedFile> files = List.of(
                new ChangedFile("First.java", "added", 1, 0, bigPatch),
                new ChangedFile("Second.java", "added", 1, 0, bigPatch)
        );

        int maxChars = 120;
        ReviewService service = new ReviewService(fakeGitHubClient(files), fakeLlm, OBJECT_MAPPER, maxChars);
        service.review("Pranava19/ai-code-reviewer", 2);

        String prompt = capturedPrompt.get();
        assertThat(prompt.length()).isLessThanOrEqualTo(maxChars);
        assertThat(prompt).contains("Skipped files:");
        assertThat(prompt).contains("Second.java (truncated)");
    }

    @Test
    void dropsCommentsNotOnAddedLines() {
        LlmClient fakeLlm = (sys, user) -> """
                {
                  "summary": "Found one real bug",
                  "comments": [
                    { "path": "App.java", "line": 10, "severity": "medium", "body": "On context line - should be dropped" },
                    { "path": "App.java", "line": 11, "severity": "high", "body": "On added line - keep" },
                    { "path": "App.java", "line": 99, "severity": "low", "body": "Non-existent line - drop" },
                    { "path": "Other.java", "line": 11, "severity": "low", "body": "Wrong file - drop" }
                  ]
                }
                """;

        List<ChangedFile> files = List.of(
                new ChangedFile("App.java", "modified", 1, 0, """
                        @@ -10,1 +10,2 @@
                         int x = 1;
                        +int y = x / 0;
                        """)
        );

        ReviewService service = new ReviewService(fakeGitHubClient(files), fakeLlm, OBJECT_MAPPER, 60000);
        ReviewResult result = service.review("Pranava19/ai-code-reviewer", 3);

        assertThat(result.summary()).isEqualTo("Found one real bug");
        assertThat(result.comments()).containsExactly(
                new ReviewComment("App.java", 11, "high", "On added line - keep")
        );
    }

    @Test
    void returnsEmptyResultOnMalformedJson() {
        LlmClient fakeLlm = (sys, user) -> "not valid json {{{";

        List<ChangedFile> files = List.of(
                new ChangedFile("App.java", "modified", 1, 0, "@@ -1,1 +1,1 @@\n+line")
        );

        ReviewService service = new ReviewService(fakeGitHubClient(files), fakeLlm, OBJECT_MAPPER, 60000);
        ReviewResult result = service.review("Pranava19/ai-code-reviewer", 4);

        assertThat(result).isEqualTo(ReviewResult.empty());
    }
}
