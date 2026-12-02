package ar.edu.uch.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ChatSafetyTest {
    private final AiSettings settings = new UsageLimiterTest().settings(10, 100, 200);
    @Test void rejectsUnverifiedCommercialProseWithoutAnyToolCall() {
        AiProvider provider = (messages, tools) -> Json.read("{\"role\":\"assistant\",\"content\":\"Precio inventado: $123\"}");
        var service = new ChatService(provider, null, settings, new UsageLimiter(settings), new SimpleMeterRegistry(), ObservationRegistry.NOOP);
        assertEquals("INVALID_TOOL", assertThrows(AiFailure.class,
                () -> service.chat(new ChatService.Request("Precio actual", List.of()), "u", "ip", "Bearer test")).code);
    }
    @Test void rejectsExcessiveToolCallsBeforeExecutingAnyTool() {
        var call = Map.of("id", "call", "type", "function", "function", Map.of("name", "buscarProductos", "arguments", AssistantIntegrationTest.arguments(20000)));
        AiProvider provider = (messages, tools) -> Json.read(Json.write(Map.of("tool_calls", Collections.nCopies(4, call))));
        var service = new ChatService(provider, null, settings, new UsageLimiter(settings), new SimpleMeterRegistry(), ObservationRegistry.NOOP);
        assertEquals("INVALID_TOOL", assertThrows(AiFailure.class,
                () -> service.chat(new ChatService.Request("Productos", List.of()), "u", "ip", "Bearer test")).code);
    }
    @Test void missingKeyFailsWithoutNetworkCall() {
        var provider = new GeminiAiProvider(settings, RestClient.builder(), new SimpleMeterRegistry());
        assertEquals("AI_CONFIGURATION", assertThrows(AiFailure.class, () -> provider.complete(List.of(), true)).code);
    }
}
