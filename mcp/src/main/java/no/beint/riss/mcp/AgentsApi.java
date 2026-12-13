package no.beint.riss.mcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Read-only discovery over one trusted, compiled AgentsAPI catalog. No HTTP or execution privileges. */
public final class AgentsApi {
    private record Entry(String id, String primary, String secondary, List<Object> row) {
        int score(List<String> tokens) {
            int score = 0;
            for (var token : tokens) {
                if (id.equalsIgnoreCase(token)) score += 10;
                else if (primary.contains(token)) score += 3;
                else if (secondary.contains(token)) score++;
                else return -1;
            }
            return score;
        }
    }

    private final Map<String, Object> operations;
    private final Map<String, Object> schemas;
    private final Map<String, Object> topics;
    private final List<Entry> index = new ArrayList<>();
    private final byte[] overview;

    /** basePath is the mount point of the discovery endpoints, for example /agentsapi. */
    public AgentsApi(byte[] catalog, String basePath) {
        var document = Json.object(Json.parse(catalog));
        checkVersion(document);
        operations = Json.object(document.remove("operations"));
        schemas = Json.object(document.remove("schemas"));
        topics = Json.object(document.remove("topics"));
        operations.forEach((id, raw) -> {
            var card = Json.object(raw);
            var method = Json.string(card.get("method"));
            var path = Json.string(card.get("path"));
            var title = card.getOrDefault("title", "");
            var primary = String.join(" ", id, method, path, title.toString(),
                    card.getOrDefault("topics", "").toString(), card.getOrDefault("keywords", "").toString());
            index.add(new Entry(id, primary.toLowerCase(Locale.ROOT),
                    card.getOrDefault("description", "").toString().toLowerCase(Locale.ROOT),
                    List.of(id, method, path, title, card.getOrDefault("effects", List.of()))));
        });
        document.put("operations", operations.size());
        document.put("get", Json.map("topics", basePath + "/topics",
                "search", basePath + "/search?q={words}&offset={offset}",
                "operation", basePath + "/operations/{id}", "schema", basePath + "/schemas/{name}"));
        document.put("guide", "Search by words, method, path or topic. Start at offset 0. Read the operation before calling. "
                + "Headers and sharedResponses refer to this index. Follow #/schemas/{name} via schema. "
                + "Missing or empty guidance means unknown. Never infer safe retries.");
        overview = Json.bytes(document);
    }

    static void checkVersion(Map<String, Object> document) {
        if (!java.math.BigDecimal.ONE.equals(document.get("agentsapi")))
            throw new IllegalArgumentException("Expected AgentsAPI version 1");
    }

    public byte[] overview() { return overview.clone(); }
    public byte[] topics() { return Json.bytes(topics); }

    public Optional<byte[]> operation(String id) {
        return Optional.ofNullable(operations.get(id)).map(value -> {
            var card = new LinkedHashMap<>(Json.object(value));
            card.put("id", id);
            return Json.bytes(card);
        });
    }

    public Optional<byte[]> schema(String name) {
        return Optional.ofNullable(schemas.get(name)).map(Json::bytes);
    }

    public byte[] search(String query, int offset) {
        if (query.length() > 256 || offset < 0) throw new IllegalArgumentException("Invalid search");
        var tokens = Arrays.stream(query.toLowerCase(Locale.ROOT).split("\\s+")).filter(s -> !s.isEmpty()).distinct().toList();
        record Match(Entry entry, int score) {}
        var matches = index.stream().map(entry -> new Match(entry, entry.score(tokens)))
                .filter(m -> m.score >= 0)
                .sorted(Comparator.comparingInt(Match::score).reversed().thenComparing(m -> m.entry.id))
                .toList();
        var rows = matches.stream().skip(offset).limit(15).map(m -> m.entry.row).toList();
        var result = Json.map("total", matches.size(), "columns", List.of("id", "method", "path", "title", "effects"), "rows", rows);
        if (offset + rows.size() < matches.size()) result.put("nextOffset", offset + rows.size());
        return Json.bytes(result);
    }
}
