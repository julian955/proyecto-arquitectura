package ar.edu.uch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.resilience4j.circuitbreaker.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Component
class GeminiAiProvider implements AiProvider {
    private final AiSettings settings;
    private final RestClient client;
    private final CircuitBreaker breaker;
    private final MeterRegistry meters;

    GeminiAiProvider(AiSettings settings, RestClient.Builder builder, MeterRegistry meters) {
        this.settings = settings; this.meters = meters;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(settings.timeoutSeconds()));
        factory.setReadTimeout(Duration.ofSeconds(settings.timeoutSeconds()));
        client = builder.clone().requestFactory(factory).baseUrl(settings.providerUrl()).build();
        breaker = CircuitBreaker.of("aiProvider", CircuitBreakerConfig.custom()
                .slidingWindowSize(settings.circuitWindow()).minimumNumberOfCalls(settings.circuitMinimumCalls())
                .failureRateThreshold(settings.circuitFailurePercent())
                .waitDurationInOpenState(Duration.ofSeconds(settings.circuitOpenSeconds()))
                .permittedNumberOfCallsInHalfOpenState(1)
                .ignoreException(e -> e instanceof AiFailure f && Set.of("AI_CONFIGURATION", "AI_QUOTA").contains(f.code))
                .build());
        meters.gauge("ai.circuit.state", breaker, b -> b.getState().getOrder());
        breaker.getEventPublisher().onStateTransition(e -> meters.counter("ai.circuit.transitions",
                "state", e.getStateTransition().getToState().name()).increment());
    }

    @Override public JsonNode complete(List<Map<String, Object>> messages, boolean tools) {
        return complete(messages, tools, ToolCatalog.responseSchema());
    }

    @Override public JsonNode complete(List<Map<String, Object>> messages, Map<String, Object> responseSchema) {
        return complete(messages, false, responseSchema);
    }

    private JsonNode complete(List<Map<String, Object>> messages, boolean tools, Map<String, Object> responseSchema) {
        if (settings.apiKey() == null || settings.apiKey().isBlank())
            throw new AiFailure(503, "AI_CONFIGURATION", "El asistente aún no está configurado. La tienda sigue disponible.");
        Map<String, Object> body = new LinkedHashMap<>();
        var contents = new ArrayList<Object>();
        var system = new ArrayList<Object>();
        var callNames = new HashMap<String, String>();
        var callProviderIds = new HashMap<String, String>();
        for (var message : messages) {
            String role = (String) message.get("role");
            if ("system".equals(role)) {
                system.add(Map.of("text", message.get("content")));
            } else if (message.containsKey("providerContent")) {
                // Replay the exact model parts, including Gemini thought signatures and call IDs.
                JsonNode content = (JsonNode) message.get("providerContent");
                contents.add(content);
                int index = 0;
                for (JsonNode part : content.path("parts")) if (part.has("functionCall")) {
                    String id = "call_" + index++;
                    callNames.put(id, part.path("functionCall").path("name").asText());
                    if (part.path("functionCall").path("id").isTextual())
                        callProviderIds.put(id, part.path("functionCall").path("id").asText());
                }
            } else if ("tool".equals(role)) {
                String id = (String) message.get("tool_call_id");
                String name = callNames.get(id);
                if (name == null) throw ToolExecutor.invalid();
                var functionResponse = new LinkedHashMap<String, Object>();
                functionResponse.put("name", name);
                functionResponse.put("response", Json.read((String) message.get("content")));
                if (callProviderIds.containsKey(id)) functionResponse.put("id", callProviderIds.get(id));
                // Gemini expects all responses to parallel calls in one user content.
                var part = Map.<String, Object>of("functionResponse", functionResponse);
                if (!contents.isEmpty() && contents.getLast() instanceof ToolResponses responses) responses.parts().add(part);
                else contents.add(new ToolResponses("user", new ArrayList<>(List.of(part))));
            } else contents.add(Map.of("role", "assistant".equals(role) ? "model" : "user",
                    "parts", List.of(Map.of("text", message.get("content")))));
        }
        body.put("contents", contents);
        body.put("systemInstruction", Map.of("parts", system));
        var generation = new LinkedHashMap<String, Object>();
        generation.put("maxOutputTokens", settings.maxOutputTokens());
        if (tools) {
            body.put("tools", List.of(Map.of("functionDeclarations", ToolCatalog.functionDeclarations())));
            body.put("toolConfig", Map.of("functionCallingConfig", Map.of("mode", "ANY")));
        } else {
            generation.put("responseMimeType", "application/json");
            generation.put("responseJsonSchema", responseSchema);
        }
        body.put("generationConfig", generation);
        String json = Json.write(body);
        // Conservative local input budget, including schemas and tool responses.
        if (json.getBytes(StandardCharsets.UTF_8).length > settings.maxInputTokens())
            throw new AiFailure(413, "CONTEXT_LIMIT", "La consulta contiene demasiada información. Probá una búsqueda más específica.");
        var sample = io.micrometer.core.instrument.Timer.start(meters);
        try {
            return breaker.executeSupplier(() -> invoke(json));
        } catch (CallNotPermittedException e) { throw AiFailure.unavailable(); }
        finally { sample.stop(meters.timer("ai.provider.duration")); }
    }

    private record ToolResponses(String role, List<Map<String, Object>> parts) {}

    private JsonNode invoke(String json) {
        try {
            String raw = client.post().uri("/models/{model}:generateContent", settings.model()).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", settings.apiKey()).body(json).retrieve().body(String.class);
            JsonNode result = Json.read(raw);
            for (String field : List.of("promptTokenCount", "candidatesTokenCount", "thoughtsTokenCount")) {
                long tokens = result.path("usageMetadata").path(field).asLong(0);
                if (tokens > 0) meters.counter("ai.provider.tokens", "type", field).increment(tokens);
            }
            if (!"STOP".equals(result.at("/candidates/0/finishReason").asText())) throw AiFailure.unavailable();
            JsonNode content = result.at("/candidates/0/content");
            if (!content.path("parts").isArray() || content.path("parts").isEmpty()) throw AiFailure.unavailable();
            var message = Json.MAPPER.createObjectNode().put("role", "assistant");
            var calls = Json.MAPPER.createArrayNode();
            var text = new StringBuilder();
            for (var part : content.path("parts")) {
                if (part.has("functionCall")) {
                    var function = part.path("functionCall");
                    if (!function.path("name").isTextual() || !function.path("args").isObject()) throw ToolExecutor.invalid();
                    String callId = "call_" + calls.size();
                    calls.addObject().put("id", callId).put("type", "function")
                            .set("function", Json.MAPPER.createObjectNode().put("name", function.path("name").asText()).put("arguments", Json.write(function.path("args"))));
                } else if (!part.path("thought").asBoolean(false) && part.path("text").isTextual()) text.append(part.path("text").asText());
            }
            message.put("content", text.toString());
            if (!calls.isEmpty()) { message.set("tool_calls", calls); message.set("providerContent", content); }
            return message;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            meters.counter("ai.provider.errors", "kind", status == 429 ? "quota" : status < 500 ? "configuration" : "transient").increment();
            if (status == 429) throw new AiFailure(503, "AI_QUOTA", "El proveedor alcanzó su límite de consumo. Intentá más tarde.");
            if (status >= 400 && status < 500) throw new AiFailure(503, "AI_CONFIGURATION", "El proveedor de IA requiere revisar su configuración.");
            throw AiFailure.unavailable();
        } catch (RestClientException e) {
            meters.counter("ai.provider.errors", "kind", "transport").increment();
            throw AiFailure.unavailable();
        }
    }
}
