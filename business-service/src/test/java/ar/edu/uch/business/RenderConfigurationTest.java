package ar.edu.uch.business;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class RenderConfigurationTest {
    @Test void buildsJdbcUrlFromManagedDatabaseProperties() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml")).forEach(env.getPropertySources()::addLast);
        env.getPropertySources().addFirst(new MapPropertySource("render-test", Map.of("PORT", "10000", "DB_HOST", "internal-db.example",
                "DB_PORT", "5432", "DB_NAME", "uch", "DB_SSLMODE", "require")));
        assertEquals("10000", env.getProperty("server.port"));
        assertEquals("jdbc:postgresql://internal-db.example:5432/uch?sslmode=require", env.getProperty("spring.datasource.url"));
    }
    @Test void disabledReplicaNeverAttemptsAConnection() {
        var repository = new ReplicaCatalogRepository("jdbc:postgresql://unreachable:5433/uch", "test", "test", false);
        assertTrue(assertThrows(java.sql.SQLException.class, repository::findAll).getMessage().contains("disabled"));
    }
}
