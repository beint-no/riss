package no.beint.riss.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Bind native operation cards to the same HTTP tool compiler used for imported contracts. */
final class AgentsApiBindings {
    private AgentsApiBindings() {}

    static Map<String, Object> bind(Map<String, Object> catalog) {
        AgentsApi.checkVersion(catalog);
        var paths = new LinkedHashMap<String, Object>();
        var headers = Json.object(catalog.get("headers"));
        var responses = Json.object(catalog.get("responses"));
        Json.object(catalog.get("operations")).forEach((id, value) -> {
            var card = Json.object(value);
            var path = Json.string(card.get("path"));
            var method = Json.string(card.get("method")).toLowerCase(Locale.ROOT);
            var parameters = new ArrayList<Object>();
            Json.objectOrEmpty(card.get("inputs")).forEach((location, group) ->
                    Json.object(group).forEach((name, input) -> {
                        var parameter = new LinkedHashMap<>(Json.object(input));
                        parameter.put("in", location);
                        parameter.put("name", name);
                        parameters.add(parameter);
                    }));
            for (var header : Json.list(card.getOrDefault("headers", List.of()))) {
                var parameter = new LinkedHashMap<>(Json.object(headers.get(header)));
                parameter.put("in", "header");
                parameter.put("name", Json.string(header));
                parameters.add(parameter);
            }
            var returns = new LinkedHashMap<>(Json.objectOrEmpty(card.get("returns")));
            for (var code : Json.list(card.getOrDefault("sharedResponses", List.of())))
                returns.put(Json.string(code), Json.object(responses.get(code)));
            var operation = Json.map("operationId", id, "parameters", parameters, "responses", returns,
                    "requestBody", card.get("body"), "summary", card.get("title"), "tags", card.get("topics"),
                    "description", card.getOrDefault("description", ""));
            if (card.containsKey("scopes")) operation.put("scopes", card.get("scopes"));
            var guidance = new LinkedHashMap<String, Object>();
            for (var key : List.of("keywords", "effects", "preconditions", "retry", "outcomes", "deprecated"))
                if (card.containsKey(key)) guidance.put(key, card.get(key));
            if (!guidance.isEmpty()) operation.put("guidance", guidance);
            var item = Json.object(paths.computeIfAbsent(path, _ -> new LinkedHashMap<>()));
            if (item.putIfAbsent(method, operation) != null)
                throw new IllegalArgumentException("Duplicate route: " + method + " " + path);
        });
        var tags = Json.object(catalog.get("topics")).entrySet().stream()
                .map(e -> Json.map("name", e.getKey(), "description", e.getValue())).toList();
        var schemas = Json.object(catalog.get("schemas"));
        return Json.map("info", catalog, "schemas", schemas, "paths", paths, "tags", tags,
                "components", Json.map("schemas", schemas, "securitySchemes", catalog.get("schemes")));
    }
}
