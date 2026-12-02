package ar.edu.uch.ai;

import java.util.*;

final class ToolCatalog {
    static final Set<String> PRODUCT_TOOLS = Set.of("listarProductos", "buscarProductos", "consultarPrecio", "consultarStock");
    static final Map<String, String> HELP = Map.of(
            "comprar", "Para comprar, seleccioná cantidades en el catálogo y presioná Confirmar pedido. La tienda valida el stock al confirmar. El asistente solo puede consultar información y no crea pedidos.",
            "catalogo", "Los productos aparecen en la sección Productos. Podés actualizar el catálogo con Actualizar. Si está en modo solo lectura, las compras están deshabilitadas temporalmente.",
            "pedidos", "Al confirmar una compra, la pantalla muestra el pedido confirmado. El asistente no tiene habilitada la consulta de pedidos privados.",
            "politicas", "El proyecto no define políticas de pagos, entregas, devoluciones o garantías. No puedo confirmar esas condiciones.",
            "alcance", "Puedo buscar productos por nombre, precio y stock, consultar precios y disponibilidad, y ayudarte con el funcionamiento de la tienda. No puedo modificar datos ni consultar pedidos privados.");

    static Map<String, Object> object(Map<String, Object> properties) {
        return Map.of("type", "object", "properties", properties, "required", properties.keySet(), "additionalProperties", false);
    }
    static Map<String, Object> enumeration(String... values) { return Map.of("type", "string", "enum", values); }
    static List<Map<String, Object>> functionDeclarations() {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("name", Map.of("type", List.of("string", "null"), "description", "Parte del nombre real; null sin filtro"));
        filters.put("productId", Map.of("type", List.of("integer", "null")));
        filters.put("minPrice", Map.of("type", List.of("number", "null")));
        filters.put("maxPrice", Map.of("type", List.of("number", "null")));
        filters.put("availability", enumeration("all", "in_stock", "out_of_stock"));
        filters.put("sort", enumeration("name", "price_asc", "price_desc", "stock_desc"));
        filters.put("limit", Map.of("type", "integer", "minimum", 1, "maximum", 20));
        var result = new ArrayList<Map<String, Object>>();
        for (String name : new TreeSet<>(PRODUCT_TOOLS)) result.add(Map.of(
                "name", name, "description", "Consulta actual de catálogo, precios y stock. Filtra por nombre, id, presupuesto y disponibilidad; no hay categorías. Máximo 20 resultados. Para recomendaciones usar stock y presupuesto.",
                "parametersJsonSchema", object(filters)));
        result.add(Map.of("name", "ayudaTienda", "description", "Instrucciones verificadas de uso de la tienda y límites del asistente",
                "parametersJsonSchema", object(Map.of("topic", enumeration("comprar", "catalogo", "pedidos", "politicas", "alcance")))));
        return result;
    }
    static Map<String, Object> responseSchema() {
        return object(Map.of(
                        "productIds", Map.of("type", "array", "items", Map.of("type", "integer")),
                        "helpTopic", enumeration("none", "comprar", "catalogo", "pedidos", "politicas", "alcance"),
                        "recommendation", Map.of("type", "boolean")));
    }
    static Map<String, Object> responseSchema(Collection<Long> productIds, Set<String> helpTopics, boolean catalogQueried) {
        var allowedTopics = new TreeSet<>(helpTopics);
        if (catalogQueried || allowedTopics.isEmpty()) allowedTopics.add("none");
        Map<String, Object> idSchema = productIds.isEmpty() ? Map.of("type", "integer")
                : Map.of("type", "integer", "enum", new TreeSet<>(productIds));
        return object(Map.of(
                "productIds", Map.of("type", "array", "items", idSchema,
                        "minItems", productIds.isEmpty() ? 0 : 1, "maxItems", Math.min(20, productIds.size())),
                "helpTopic", Map.of("type", "string", "enum", allowedTopics),
                "recommendation", Map.of("type", "boolean")));
    }
    private ToolCatalog() {}
}
