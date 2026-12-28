package com.pranav.aicodereviewer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class GeminiClientTest {

    private static final String TEST_API_KEY = "super-secret-gemini-key";
    private static final String MODEL = "gemini-3.5-flash-lite";

    private MockRestServiceServer mockServer;
    private GeminiClient geminiClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        geminiClient = new GeminiClient(builder, new ObjectMapper(), TEST_API_KEY, MODEL, 0L);
    }

    @Test
    void generateJsonReturnsCandidateTextAndDoesNotLogKey(CapturedOutput output) {
        String expectedJson = "{\"summary\":\"Looks good\",\"comments\":[]}";
        String apiResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "text": "{\\"summary\\":\\"Looks good\\",\\"comments\\":[]}" }
                        ]
                      }
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", TEST_API_KEY))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("sys prompt"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value("user prompt"))
                .andExpect(jsonPath("$.generationConfig.temperature").value(0.2))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.summary.type").value("STRING"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.comments.items.properties.severity.enum[0]")
                        .value("high"))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        String result = geminiClient.generateJson("sys prompt", "user prompt");

        assertThat(result).isEqualTo(expectedJson);
        assertThat(output.getAll()).doesNotContain(TEST_API_KEY);
        mockServer.verify();
    }

    @Test
    void generateJsonRetriesOn503AndReturnsSuccess(CapturedOutput output) {
        String expectedJson = "{\"summary\":\"Looks good\",\"comments\":[]}";
        String apiResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "text": "{\\"summary\\":\\"Looks good\\",\\"comments\\":[]}" }
                        ]
                      }
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", TEST_API_KEY))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        mockServer.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", TEST_API_KEY))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        String result = geminiClient.generateJson("sys", "user");

        assertThat(result).isEqualTo(expectedJson);
        assertThat(output.getAll()).contains("503").contains("attempt 1/3");
        assertThat(output.getAll()).doesNotContain(TEST_API_KEY);
        mockServer.verify();
    }

    @Test
    void generateJsonThrowsTooManyRequestsOn429WithoutLoggingKey(CapturedOutput output) {
        for (int i = 0; i < GeminiClient.MAX_ATTEMPTS; i++) {
            mockServer.expect(requestTo(
                            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("x-goog-api-key", TEST_API_KEY))
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        }

        assertThatThrownBy(() -> geminiClient.generateJson("sys", "user"))
                .isInstanceOf(HttpClientErrorException.TooManyRequests.class)
                .hasMessageNotContaining(TEST_API_KEY);
        assertThat(output.getAll()).doesNotContain(TEST_API_KEY);
        mockServer.verify();
    }

    @Test
    void generateJsonThrowsServerErrorOn500WithoutLoggingKey(CapturedOutput output) {
        mockServer.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", TEST_API_KEY))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> geminiClient.generateJson("sys", "user"))
                .isInstanceOf(HttpServerErrorException.InternalServerError.class)
                .hasMessageNotContaining(TEST_API_KEY);
        assertThat(output.getAll()).doesNotContain(TEST_API_KEY);
        mockServer.verify();
    }
}
