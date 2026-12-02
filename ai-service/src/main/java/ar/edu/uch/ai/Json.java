package ar.edu.uch.ai;

import com.fasterxml.jackson.databind.*;

final class Json {
    static final ObjectMapper MAPPER = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    static JsonNode read(String value) {
        try { return MAPPER.readTree(value); }
        catch (Exception e) { throw new AiFailure(502, "INVALID_AI_RESPONSE", "No pude verificar la respuesta del asistente. Intentá nuevamente."); }
    }
    static String write(Object value) {
        try { return MAPPER.writeValueAsString(value); }
        catch (Exception e) { throw new IllegalStateException("JSON serialization failed"); }
    }
    private Json() {}
}
