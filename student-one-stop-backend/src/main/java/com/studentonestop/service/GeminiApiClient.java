package com.studentonestop.service;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.HttpOptions;
import jakarta.annotation.PreDestroy;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class GeminiApiClient {
    private static final Logger log = LoggerFactory.getLogger(GeminiApiClient.class);
    private static final int REQUEST_TIMEOUT_MILLIS = 120_000;

    private final String apiKey;
    private final String model;
    private final GeminiCall call;
    private volatile Client client;

    @Autowired
    public GeminiApiClient(
        @Value("${GOOGLE_API_KEY:}") String apiKey,
        @Value("${app.ai.model:gemini-3.8-flash}") String model
    ) {
        this(apiKey, model, null);
    }

    GeminiApiClient(String apiKey, String model, GeminiCall testCall) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
        this.call = testCall == null ? this::callGoogle : testCall;
    }

    public GenerateContentResponse generate(Content content, GenerateContentConfig config) {
        if (apiKey.isBlank()) {
            throw unavailable("The AI counsellor is not configured. Set GOOGLE_API_KEY in the backend environment.");
        }
        if (model.isBlank()) {
            throw unavailable("The AI counsellor model is not configured. Set GEMINI_MODEL in the backend environment.");
        }

        try {
            return call.generate(model, content, config);
        } catch (ApiException e) {
            log.warn("Gemini API request failed with HTTP {} ({})", e.code(), e.status());
            if (e.code() == 400 || e.code() == 401 || e.code() == 403 || e.code() == 404) {
                throw unavailable("Gemini rejected the API key, model, or request schema. Check GOOGLE_API_KEY, GEMINI_MODEL, and the backend request settings.");
            }
            if (e.code() == 429) {
                throw unavailable("The AI counsellor is busy. Wait a moment and try again.");
            }
            if (e.code() == 408 || e.code() == 504) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "The AI counsellor took too long to respond. Please try again.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI counsellor could not answer just now. Please try again.");
        } catch (UncheckedIOException e) {
            Throwable cause = e.getCause();
            log.warn("Gemini API transport failed ({})", cause == null ? "unknown" : cause.getClass().getSimpleName());
            if (cause instanceof InterruptedIOException) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "The AI counsellor took too long to respond. Please try again.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "We could not reach the AI counsellor. Please try again.");
        }
    }

    private GenerateContentResponse callGoogle(String requestedModel, Content content, GenerateContentConfig config) {
        return client().models.generateContent(requestedModel, content, config);
    }

    private Client client() {
        Client current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    current = Client.builder()
                        .apiKey(apiKey)
                        .httpOptions(HttpOptions.builder().timeout(REQUEST_TIMEOUT_MILLIS).build())
                        .build();
                    client = current;
                }
            }
        }
        return current;
    }

    @PreDestroy
    void close() {
        Client current = client;
        if (current != null) {
            current.close();
        }
    }

    private static ResponseStatusException unavailable(String message) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}

@FunctionalInterface
interface GeminiCall {
    GenerateContentResponse generate(String model, Content content, GenerateContentConfig config);
}
