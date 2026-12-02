package ar.edu.uch.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class RenderConfigurationTest {
    @Test void resolvesPublicHttpsHostsAndDynamicPortWithoutChangingLocalDefaults() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml")).forEach(env.getPropertySources()::addLast);
        env.getPropertySources().addFirst(new MapPropertySource("render-test", Map.of("PORT", "10000", "SERVICE_SCHEME", "https",
                "AUTH_HOSTPORT", "auth.example.com", "BUSINESS_HOSTPORT", "business.example.com", "AI_HOSTPORT", "ai.example.com")));
        assertEquals("10000", env.getProperty("server.port"));
        assertEquals("https://auth.example.com", env.getProperty("spring.cloud.gateway.server.webflux.routes[0].uri"));
        assertEquals("https://ai.example.com", env.getProperty("spring.cloud.gateway.server.webflux.routes[1].uri"));
        assertEquals("https://business.example.com", env.getProperty("spring.cloud.gateway.server.webflux.routes[2].uri"));
        env.getPropertySources().addFirst(new MapPropertySource("explicit-url", Map.of("AI_URL", "http://localhost:8083")));
        assertEquals("http://localhost:8083", env.getProperty("spring.cloud.gateway.server.webflux.routes[1].uri"));
    }
}
