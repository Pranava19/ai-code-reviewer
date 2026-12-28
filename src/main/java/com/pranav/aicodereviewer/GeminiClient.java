package com.pranav.aicodereviewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Gemini REST API implementation of {@link LlmClient}.
 */
@Slf4j
@Component
public class GeminiClient implements LlmClient {

    static final String GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com";
    static final String API_KEY_HEADER = "x-goog-api-key";
    static final int MAX_ATTEMPTS = 3;
    static final long DEFAULT_INITIAL_BACKOFF_MS = 1000L;

    private static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
            "type", "OBJECT",
            "properties", Map.of(
                    "summary", Map.of("type", "STRING"),
                    "comments", Map.of(
                            "type", "ARRAY",
                            "items", Map.of(
                                    "type", "OBJECT",
                                    "properties", Map.of(
                                            "path", Map.of("type", "STRING"),
                                            "line", Map.of("type", "INTEGER"),
                                            "severity", Map.of(
                                                    "type", "STRING",
                                                    "enum", List.of("high", "medium", "low")
                                            ),
                                            "body", Map.of("type", "STRING")
                                    ),
                                    "required", List.of("path", "line", "severity", "body")
                            )
                    )
            ),
            "required", List.of("summary", "comments")
    );

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final long initialBackoffMs;

    @Autowired
    public GeminiClient(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-3.5-flash-lite}") String model
    ) {
        this(restClientBuilder, objectMapper, apiKey, model, DEFAULT_INITIAL_BACKOFF_MS);
    }

    GeminiClient(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            String apiKey,
            String model,
            long initialBackoffMs
    ) {
        this.objectMapper = objectMapper;
        this.model = model;
        this.initialBackoffMs = initialBackoffMs;

        RestClient.Builder configured = restClientBuilder.baseUrl(GEMINI_API_BASE_URL);
        if (apiKey != null && !apiKey.isBlank()) {
            configured.defaultHeader(API_KEY_HEADER, apiKey);
        }
        this.restClient = configured.build();
    }

    @Override
    public String generateJson(String systemPrompt, String userPrompt) {
        Map<String, Object> requestBody = Map.of(
                "systemInstruction", Map.of(
                        "parts", List.of(Map.of("text", systemPrompt))
                ),
                "contents", List.of(Map.of(
                        "parts", List.of(Map.of("text", userPrompt))
                )),
                "generationConfig", Map.of(
                        "temperature", 0.2,
                        "responseMimeType", "application/json",
                        "responseSchema", RESPONSE_SCHEMA
                )
        );

        String rawResponse = executeWithRetry(requestBody);

        if (rawResponse == null || rawResponse.isBlank()) {
            throw new IllegalStateException("Gemini API returned an empty response");
        }

        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (textNode.isMissingNode() || textNode.isNull()) {
                throw new IllegalStateException("Gemini API response did not contain candidates[0].content.parts[0].text");
            }
            return textNode.asText();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to parse Gemini API response", e);
        }
    }

    private String executeWithRetry(Map<String, Object> requestBody) {
        long backoffMs = initialBackoffMs;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return restClient.post()
                        .uri("/v1beta/models/{model}:generateContent", model)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(requestBody)
                        .retrieve()
                        .body(String.class);
            } catch (HttpClientErrorException.TooManyRequests | HttpServerErrorException.ServiceUnavailable e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw e;
                }
                log.warn("Gemini API returned {} on attempt {}/{}; retrying in {} ms",
                        e.getStatusCode().value(), attempt, MAX_ATTEMPTS, backoffMs);
                sleep(backoffMs, e);
                backoffMs *= 2;
            }
        }
        throw new IllegalStateException("Exhausted Gemini API retry attempts");
    }

    private void sleep(long backoffMs, RestClientResponseException cause) {
        if (backoffMs <= 0) {
            return;
        }
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying Gemini API request", cause);
        }
    }
}
