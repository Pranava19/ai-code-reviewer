package com.pranav.aicodereviewer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WebhookController.class)
@Import(SignatureVerifier.class)
@TestPropertySource(properties = "github.webhook.secret=test-secret")
class WebhookControllerTest {

    private static final String SECRET = "test-secret";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PullRequestDiffService pullRequestDiffService;

    @Test
    void returns202ForHandledPullRequestEventWithInstallation() throws Exception {
        byte[] body = """
                {
                  "action": "opened",
                  "repository": { "full_name": "Pranava19/ai-code-reviewer" },
                  "pull_request": { "number": 42, "head": { "sha": "abc123def" } },
                  "installation": { "id": 999 }
                }
                """.getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/webhook/github")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", SignatureVerifierTest.sign(body, SECRET))
                        .content(body))
                .andExpect(status().isAccepted());

        verify(pullRequestDiffService).fetchAndLogDiff(
                new WebhookController.PullRequestPayload("Pranava19/ai-code-reviewer", 42, "abc123def", 999L));
    }

    @Test
    void returns202ForSynchronizeAndReopenedWithoutInstallation() throws Exception {
        for (String action : new String[]{"synchronize", "reopened"}) {
            byte[] body = ("""
                    {
                      "action": "%s",
                      "repository": { "full_name": "Pranava19/ai-code-reviewer" },
                      "pull_request": { "number": 7, "head": { "sha": "deadbeef" } }
                    }
                    """.formatted(action)).getBytes(StandardCharsets.UTF_8);

            mockMvc.perform(post("/webhook/github")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("X-GitHub-Event", "pull_request")
                            .header("X-Hub-Signature-256", SignatureVerifierTest.sign(body, SECRET))
                            .content(body))
                    .andExpect(status().isAccepted());
        }
    }

    @Test
    void returns200ForIgnoredPullRequestAction() throws Exception {
        byte[] body = """
                {
                  "action": "closed",
                  "repository": { "full_name": "Pranava19/ai-code-reviewer" },
                  "pull_request": { "number": 42, "head": { "sha": "abc123def" } }
                }
                """.getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/webhook/github")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", SignatureVerifierTest.sign(body, SECRET))
                        .content(body))
                .andExpect(status().isOk());

        verifyNoInteractions(pullRequestDiffService);
    }

    @Test
    void returns200ForNonPullRequestEvent() throws Exception {
        byte[] body = "{\"zen\":\"Keep it logically awesome.\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/webhook/github")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "ping")
                        .header("X-Hub-Signature-256", SignatureVerifierTest.sign(body, SECRET))
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void returns401ForInvalidSignature() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/webhook/github")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=invalid")
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returns401ForMissingSignatureHeader() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/webhook/github")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .content(body))
                .andExpect(status().isUnauthorized());
    }
}
