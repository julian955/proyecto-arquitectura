package ar.edu.uch.ai;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class RenderConfigurationTest {
    @Test void usesPublicHttpsBusinessHostAndDynamicPort() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml")).forEach(env.getPropertySources()::addLast);
        env.getPropertySources().addFirst(new MapPropertySource("render-test", Map.of("PORT", "10000", "SERVICE_SCHEME", "https", "BUSINESS_HOSTPORT", "business.example.com")));
        assertEquals("10000", env.getProperty("server.port"));
        assertEquals("https://business.example.com", env.getProperty("ai.business-url"));
    }
}
