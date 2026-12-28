package com.pranav.aicodereviewer;

/**
 * Abstraction over LLM providers that return structured JSON responses.
 */
public interface LlmClient {

    String generateJson(String systemPrompt, String userPrompt);
}
