package com.pranav.aicodereviewer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GitHubClientTest {

    private static final String TEST_TOKEN = "test-token";

    private MockRestServiceServer mockServer;
    private GitHubClient gitHubClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        gitHubClient = new GitHubClient(builder, TEST_TOKEN);
    }

    @Test
    void fetchDiffReturnsRawDiffWithExpectedHeaders() {
        String expectedDiff = "diff --git a/README.md b/README.md\n+hello\n";

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/42"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github.v3.diff"))
                .andRespond(withSuccess(expectedDiff, MediaType.TEXT_PLAIN));

        String actualDiff = gitHubClient.fetchDiff("Pranava19/ai-code-reviewer", 42);

        assertThat(actualDiff).isEqualTo(expectedDiff);
        mockServer.verify();
    }

    @Test
    void fetchDiffThrowsNotFoundOn404() {
        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/999"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> gitHubClient.fetchDiff("Pranava19/ai-code-reviewer", 999))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
        mockServer.verify();
    }

    @Test
    void listFilesFollowsLinkHeaderPagination() {
        HttpHeaders page1Headers = new HttpHeaders();
        page1Headers.add(HttpHeaders.LINK,
                "<https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/7/files?per_page=100&page=2>; rel=\"next\", " +
                        "<https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/7/files?per_page=100&page=2>; rel=\"last\"");

        String page1Body = """
                [
                  {
                    "sha": "ignored",
                    "filename": "README.md",
                    "status": "modified",
                    "additions": 3,
                    "deletions": 1,
                    "patch": "@@ -1 +1 @@\\n-old\\n+new"
                  }
                ]
                """;

        String page2Body = """
                [
                  {
                    "sha": "ignored2",
                    "filename": "src/Main.java",
                    "status": "added",
                    "additions": 10,
                    "deletions": 0,
                    "patch": "@@ -0,0 +1,10 @@\\n+class Main {}"
                  }
                ]
                """;

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/7/files?per_page=100"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andRespond(withSuccess(page1Body, MediaType.APPLICATION_JSON).headers(page1Headers));

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/7/files?per_page=100&page=2"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andRespond(withSuccess(page2Body, MediaType.APPLICATION_JSON));

        List<ChangedFile> files = gitHubClient.listFiles("Pranava19/ai-code-reviewer", 7);

        assertThat(files).hasSize(2);
        assertThat(files.get(0)).isEqualTo(new ChangedFile(
                "README.md", "modified", 3, 1, "@@ -1 +1 @@\n-old\n+new"));
        assertThat(files.get(1)).isEqualTo(new ChangedFile(
                "src/Main.java", "added", 10, 0, "@@ -0,0 +1,10 @@\n+class Main {}"));
        mockServer.verify();
    }

    @Test
    void postReviewSendsInlineCommentsWithExpectedPayload() {
        ReviewResult result = new ReviewResult(
                "Found a resource leak.",
                List.of(new ReviewComment("src/Sample.java", 10, "high", "Close the reader."))
        );

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/2/reviews"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github+json"))
                .andExpect(jsonPath("$.commit_id").value("abc123"))
                .andExpect(jsonPath("$.event").value("COMMENT"))
                .andExpect(jsonPath("$.body").value("Found a resource leak."))
                .andExpect(jsonPath("$.comments[0].path").value("src/Sample.java"))
                .andExpect(jsonPath("$.comments[0].line").value(10))
                .andExpect(jsonPath("$.comments[0].side").value("RIGHT"))
                .andExpect(jsonPath("$.comments[0].body").value("**[HIGH]** Close the reader."))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gitHubClient.postReview("Pranava19/ai-code-reviewer", 2, "abc123", result);

        mockServer.verify();
    }

    @Test
    void postReviewWithEmptyCommentsNotesNoIssuesFound() {
        ReviewResult result = new ReviewResult("Diff looks clean.", List.of());

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/2/reviews"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github+json"))
                .andExpect(jsonPath("$.commit_id").value("abc123"))
                .andExpect(jsonPath("$.event").value("COMMENT"))
                .andExpect(jsonPath("$.body").value("Diff looks clean.\n\nNo issues found."))
                .andExpect(jsonPath("$.comments").isEmpty())
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gitHubClient.postReview("Pranava19/ai-code-reviewer", 2, "abc123", result);

        mockServer.verify();
    }

    @Test
    void postReviewFallsBackToSummaryOnlyOn422() {
        ReviewResult result = new ReviewResult(
                "Found a resource leak.",
                List.of(new ReviewComment("src/Sample.java", 10, "high", "Close the reader."))
        );

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/2/reviews"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.comments[0].path").value("src/Sample.java"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

        mockServer.expect(requestTo("https://api.github.com/repos/Pranava19/ai-code-reviewer/pulls/2/reviews"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.commit_id").value("abc123"))
                .andExpect(jsonPath("$.event").value("COMMENT"))
                .andExpect(jsonPath("$.comments").isEmpty())
                .andExpect(jsonPath("$.body", containsString("Found a resource leak.")))
                .andExpect(jsonPath("$.body", containsString("src/Sample.java:10")))
                .andExpect(jsonPath("$.body", containsString("**[HIGH]** Close the reader.")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gitHubClient.postReview("Pranava19/ai-code-reviewer", 2, "abc123", result);

        mockServer.verify();
    }
}
