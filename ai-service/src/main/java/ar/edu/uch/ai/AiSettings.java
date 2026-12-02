package ar.edu.uch.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ai")
public record AiSettings(String provider, String apiKey, String model, String providerUrl, String businessUrl,
        int timeoutSeconds, int businessTimeoutSeconds, int maxMessageChars, int maxHistoryMessages,
        int maxContextChars, int maxInputTokens, int maxOutputTokens, int maxToolCalls,
        int requestsPerMinute, int requestsPerIp, int globalRequestsPerDay, int maxConcurrent,
        int circuitWindow, int circuitMinimumCalls, float circuitFailurePercent, int circuitOpenSeconds) {
    public AiSettings {
        if (timeoutSeconds < 1 || businessTimeoutSeconds < 1 || maxMessageChars < 1 || maxHistoryMessages < 0
                || maxContextChars < maxMessageChars || maxInputTokens < 1024 || maxOutputTokens < 128
                || maxToolCalls < 1 || maxToolCalls > 4 || requestsPerMinute < 1 || requestsPerIp < 1
                || globalRequestsPerDay < 1 || maxConcurrent < 1) throw new IllegalArgumentException("Invalid AI limits");
        if (!"gemini".equals(provider)) throw new IllegalArgumentException("Unsupported AI_PROVIDER (use gemini)");
        if (model == null || !model.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) throw new IllegalArgumentException("Invalid AI_MODEL");
        var uri = java.net.URI.create(providerUrl);
        if (!"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme()) &&
                java.util.Set.of("localhost", "127.0.0.1").contains(uri.getHost())))
            throw new IllegalArgumentException("AI_PROVIDER_URL requires HTTPS (except loopback tests)");
    }
}
