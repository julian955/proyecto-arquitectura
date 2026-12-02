package ar.edu.uch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.*;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.*;

@Component
class ToolExecutor {
    record Result(List<BusinessClient.Product> products, String helpTopic, int matchedCount) {}
    private static final Set<String> FIELDS = Set.of("name", "productId", "minPrice", "maxPrice", "availability", "sort", "limit");
    private final BusinessClient business;
    private final ObservationRegistry observations;
    private final MeterRegistry meters;
    ToolExecutor(BusinessClient business, ObservationRegistry observations, MeterRegistry meters) {
        this.business = business; this.observations = observations; this.meters = meters;
    }
    Result execute(String name, JsonNode args, String authorization) {
        if (!ToolCatalog.PRODUCT_TOOLS.contains(name) && !"ayudaTienda".equals(name)) throw invalid();
        return Observation.createNotStarted("ai.tool", observations).lowCardinalityKeyValue("tool", name).observe(() -> {
            meters.counter("ai.tools", "tool", name).increment();
            if ("ayudaTienda".equals(name)) {
                checkFields(args, Set.of("topic"));
                String topic = args.path("topic").asText();
                if (!ToolCatalog.HELP.containsKey(topic)) throw invalid();
                return new Result(List.of(), topic, 0);
            }
            checkFields(args, FIELDS);
            if (!args.path("name").isNull() && (!args.path("name").isTextual() || args.path("name").asText().length() > 100)) throw invalid();
            String query = args.path("name").asText("").strip().toLowerCase(Locale.ROOT);
            Long id = null;
            if (!args.path("productId").isNull()) {
                if (!args.path("productId").isIntegralNumber() || !args.path("productId").canConvertToLong() || args.path("productId").asLong() < 1) throw invalid();
                id = args.path("productId").asLong();
            }
            BigDecimal min = price(args.get("minPrice")), max = price(args.get("maxPrice"));
            if (min != null && max != null && min.compareTo(max) > 0) throw invalid();
            String availability = args.path("availability").asText(), sort = args.path("sort").asText();
            if (!Set.of("all", "in_stock", "out_of_stock").contains(availability) || !Set.of("name", "price_asc", "price_desc", "stock_desc").contains(sort)) throw invalid();
            if (!args.path("limit").isIntegralNumber() || !args.path("limit").canConvertToInt()) throw invalid();
            int limit = args.path("limit").asInt();
            if (limit < 1 || limit > 20) throw invalid();
            final Long productId = id;
            Comparator<BusinessClient.Product> comparator = switch (sort) {
                case "price_asc" -> Comparator.comparing(BusinessClient.Product::price);
                case "price_desc" -> Comparator.comparing(BusinessClient.Product::price).reversed();
                case "stock_desc" -> Comparator.comparingInt(BusinessClient.Product::stock).reversed();
                default -> Comparator.comparing(BusinessClient.Product::name);
            };
            var matches = business.products(authorization).stream()
                    .filter(p -> query.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(query))
                    .filter(p -> productId == null || p.id() == productId)
                    .filter(p -> min == null || p.price().compareTo(min) >= 0)
                    .filter(p -> max == null || p.price().compareTo(max) <= 0)
                    .filter(p -> "all".equals(availability) || ("in_stock".equals(availability) ? p.stock() > 0 : p.stock() == 0))
                    .sorted(comparator.thenComparingLong(BusinessClient.Product::id)).toList();
            return new Result(matches.stream().limit(limit).toList(), "none", matches.size());
        });
    }
    static void checkFields(JsonNode args, Set<String> expected) {
        if (args == null || !args.isObject()) throw invalid();
        Set<String> fields = new HashSet<>(); args.fieldNames().forEachRemaining(fields::add);
        if (!fields.equals(expected)) throw invalid("fields_mismatch");
    }
    private static BigDecimal price(JsonNode value) {
        if (value.isNull()) return null;
        if (!value.isNumber() || value.decimalValue().signum() < 0 || value.decimalValue().compareTo(new BigDecimal("9999999999.99")) > 0) throw invalid();
        return value.decimalValue();
    }
    static AiFailure invalid() { return invalid("arguments_or_tool"); }
    static AiFailure invalid(String reason) {
        // Fixed internal reason only: never log model arguments, user text, tokens or keys.
        org.slf4j.LoggerFactory.getLogger(ToolExecutor.class).warn("AI validation rejected: {}", reason);
        return new AiFailure(502, "INVALID_TOOL", "No pude validar la consulta solicitada por la IA. Probá reformularla.");
    }
}
