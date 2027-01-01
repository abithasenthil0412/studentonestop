package com.studentonestop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.genai.errors.ClientException;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Part;
import java.io.UncheckedIOException;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.web.server.ResponseStatusException;

class AiCounsellorServiceTest {
    private static final String MODEL = "gemini-3.8-flash";

    @Test
    void springCreatesOneGeminiClientUsingConfiguredConstructor() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("test", Map.of(
                    "GOOGLE_API_KEY", "test-only-key",
                    "app.ai.model", MODEL)));
            context.addBeanFactoryPostProcessor(new PropertySourcesPlaceholderConfigurer());
            context.register(GeminiApiClient.class);
            context.refresh();

            assertEquals(1, context.getBeanNamesForType(GeminiApiClient.class).length);
            assertNotNull(context.getBean(GeminiApiClient.class));
        }
    }

    @Test
    void missingApiKeyReturnsAConfigurationErrorWithoutCallingGemini() {
        GeminiApiClient gemini = new GeminiApiClient("", MODEL, (model, prompt, config) -> {
            throw new AssertionError("Gemini must not be called without an API key");
        });

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class,
            () -> gemini.generate(Content.fromParts(Part.fromText("Answer this")), GenerateContentConfig.builder().build()));

        assertEquals(503, error.getStatusCode().value());
        assertTrue(error.getReason().contains("GOOGLE_API_KEY"));
    }

    @Test
    void invalidApiKeyReturnsASafeConfigurationError() {
        GeminiApiClient gemini = new GeminiApiClient("test-only-key", MODEL, (model, prompt, config) -> {
            throw new ClientException(403, "PERMISSION_DENIED", "provider response must not be returned to clients");
        });

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class,
            () -> gemini.generate(Content.fromParts(Part.fromText("Answer this")), GenerateContentConfig.builder().build()));

        assertEquals(503, error.getStatusCode().value());
        assertTrue(error.getReason().contains("GOOGLE_API_KEY"));
        assertFalse(error.getReason().contains("provider response"));
        assertFalse(error.getReason().contains("test-only-key"));
    }

    @Test
    void upstreamTimeoutReturnsGatewayTimeout() {
        GeminiApiClient gemini = new GeminiApiClient("test-only-key", MODEL, (model, prompt, config) -> {
            throw new UncheckedIOException(new SocketTimeoutException("timed out"));
        });

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class,
            () -> gemini.generate(Content.fromParts(Part.fromText("Answer this")), GenerateContentConfig.builder().build()));

        assertEquals(504, error.getStatusCode().value());
        assertTrue(error.getReason().contains("too long"));
    }

    @Test
    void parsesGeminiJsonAndReturnsOnlyGroundedWebSourcesForResearch() {
        GenerateContentResponse response = GenerateContentResponse.fromJson("""
            {
              "candidates": [{
                "content": {
                  "role": "model",
                  "parts": [{"text": "{\\"answer\\":\\"Check the official admission page.\\",\\"chance\\":\\"Cannot say\\",\\"about_demo_college\\":false,\\"cutoffs\\":[],\\"next_steps\\":[]}"}]
                },
                "groundingMetadata": {
                  "groundingChunks": [
                    {"web": {"uri": "https://example.edu/admissions", "title": "Admissions"}}
                  ]
                }
              }]
            }
            """);
        AtomicReference<GenerateContentConfig> capturedConfig = new AtomicReference<>();
        GeminiApiClient gemini = new GeminiApiClient("test-only-key", MODEL, (model, prompt, config) -> {
            assertEquals(MODEL, model);
            capturedConfig.set(config);
            return response;
        });
        AiCounsellorService service = new AiCounsellorService(gemini);

        AiCounsellorService.Researched result = service.research(
            "Answer using reliable sources",
            Map.of("latest_message", "What is the admission process?"),
            5,
            JsonSchema.object("answer", JsonSchema.string()));

        assertEquals("Check the official admission page.", result.answer().path("answer").asText());
        assertTrue(result.sources().contains("https://example.edu/admissions"));
        assertNotNull(capturedConfig.get());
        assertEquals("application/json", capturedConfig.get().responseMimeType().orElseThrow());
        assertTrue(capturedConfig.get().tools().isPresent());
    }
}
