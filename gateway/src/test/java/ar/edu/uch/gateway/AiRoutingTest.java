package ar.edu.uch.gateway;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class AiRoutingTest {
    static HttpServer backend;
    static ConfigurableApplicationContext app;
    static String base, jwt;
    static AtomicBoolean unavailable = new AtomicBoolean();
    static AtomicReference<String> trace = new AtomicReference<>(), authorization = new AtomicReference<>();
    @BeforeAll static void start() throws Exception {
        backend = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        backend.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            exchange.getRequestBody().readAllBytes();
            trace.set(exchange.getRequestHeaders().getFirst("traceparent"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(unavailable.get() && path.equals("/chat") ? 503 : 200, bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        backend.start();
        String secret = "gateway-test-secret-at-least-32-bytes-long";
        jwt = Jwts.builder().subject("client").claim("role", "CLIENT").signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
        String url = "http://127.0.0.1:" + backend.getAddress().getPort();
        app = new SpringApplicationBuilder(GatewayApplication.class).run("--server.port=0", "--JWT_SECRET=" + secret,
                "--AI_URL=" + url, "--BUSINESS_URL=" + url, "--AUTH_URL=" + url,
                "--management.tracing.export.otlp.enabled=false", "--management.otlp.metrics.export.enabled=false", "--debug=false");
        base = "http://127.0.0.1:" + ((WebServerApplicationContext)app).getWebServer().getPort();
    }
    @AfterAll static void stop() { if (app != null) app.close(); if (backend != null) backend.stop(0); }
    HttpResponse<String> send(String path, boolean authenticated) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).header("traceparent", "00-0123456789abcdef0123456789abcdef-0123456789abcdef-01");
        if (authenticated) request.header("Authorization", "Bearer " + jwt);
        if (path.endsWith("chat")) request.POST(HttpRequest.BodyPublishers.ofString("{}"));
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    @Test void aiRoutePrecedesBusinessRouteAndPreservesJwtAndTrace() throws Exception {
        unavailable.set(false);
        var response = send("/api/ai/chat", true);
        assertEquals(200, response.statusCode()); assertEquals("/chat", response.body());
        assertEquals("Bearer " + jwt, authorization.get());
        assertNotNull(trace.get()); assertTrue(trace.get().contains("0123456789abcdef0123456789abcdef"));
        assertTrue(response.headers().firstValue("X-Trace-Id").isPresent());
    }
    @Test void rejectsUnauthenticatedAssistantRequest() throws Exception { assertEquals(401, send("/api/ai/chat", false).statusCode()); }
    @Test void businessRemainsAvailableWhenAiFails() throws Exception {
        unavailable.set(true);
        try {
            assertEquals(503, send("/api/ai/chat", true).statusCode());
            var response = send("/api/articulos", true); assertEquals(200, response.statusCode()); assertEquals("/articulos", response.body());
        } finally { unavailable.set(false); }
    }
}
