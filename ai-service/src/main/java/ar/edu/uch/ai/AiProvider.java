package ar.edu.uch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

public interface AiProvider {
    JsonNode complete(List<Map<String, Object>> messages, boolean tools);

    default JsonNode complete(List<Map<String, Object>> messages, Map<String, Object> responseSchema) {
        return complete(messages, false);
    }
}
