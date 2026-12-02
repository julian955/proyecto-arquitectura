package ar.edu.uch.ai;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;

@Component
class BusinessClient {
    record Product(long id, String name, BigDecimal price, int stock) {}
    private final RestClient client;
    BusinessClient(AiSettings settings, RestClient.Builder builder) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(settings.businessTimeoutSeconds()));
        factory.setReadTimeout(Duration.ofSeconds(settings.businessTimeoutSeconds()));
        client = builder.clone().baseUrl(settings.businessUrl()).requestFactory(factory).build();
    }
    List<Product> products(String authorization) {
        try {
            var response = client.get().uri("/articulos").header("Authorization", authorization).retrieve().toEntity(String.class);
            // A replica may lag: never represent fallback prices/stock as current.
            if (!"primary".equals(response.getHeaders().getFirst("X-Catalog-Mode"))) throw unavailable();
            var root = Json.read(response.getBody());
            if (!root.isArray() || root.size() > 1000) throw unavailable();
            List<Product> products = new ArrayList<>();
            Set<Long> ids = new HashSet<>();
            for (var node : root) {
                if (!node.path("id").isIntegralNumber() || !node.path("id").canConvertToLong() || node.path("id").asLong() <= 0
                        || !node.path("name").isTextual() || node.path("name").asText().isBlank()
                        || node.path("name").asText().length() > 200 || !node.path("price").isNumber()
                        || node.path("price").decimalValue().signum() < 0 || !node.path("stock").isIntegralNumber()
                        || !node.path("stock").canConvertToInt() || node.path("stock").asInt() < 0
                        || !ids.add(node.path("id").asLong())) throw unavailable();
                products.add(new Product(node.path("id").asLong(), node.path("name").asText(),
                        node.path("price").decimalValue(), node.path("stock").asInt()));
            }
            return products;
        } catch (RestClientException e) { throw unavailable(); }
    }
    static AiFailure unavailable() { return new AiFailure(503, "CATALOG_UNAVAILABLE", "No puedo verificar los precios y el stock actuales. Los datos están temporalmente no disponibles."); }
}
