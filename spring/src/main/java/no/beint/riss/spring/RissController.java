package no.beint.riss.spring;

import jakarta.servlet.http.HttpServletRequest;
import no.beint.riss.SpecSet;
import no.beint.riss.SpecSets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Serves compiled specs on a fixed convention:
 * {@code GET /openapi}, {@code GET /openapi.json}, and {@code GET /openapi/ui} when there is one document;
 * {@code GET /openapi/{name}} and {@code GET /openapi/{name}/ui} when an app publishes more than one document
 * (with {@code GET /openapi.json} serving {@code riss.primary-document} when configured).
 */
@RestController
public class RissController {
    private static final byte[][] UI = loadUi();
    private static final int UI_SIZE = Arrays.stream(UI).mapToInt(part -> part.length).sum();

    private final List<SpecSet> specs;
    private final RissProperties properties;
    private final Map<String, RissSpecResponse.Encoded> documents;
    private final RissSpecResponse.Encoded primaryDocument;

    public RissController(RissProperties properties) {
        this(SpecSets.load(), properties);
    }

    RissController(List<SpecSet> specs, RissProperties properties) {
        this.specs = specs.stream().filter(spec -> spec.json() != null).toList();
        this.properties = properties;
        var encoded = new LinkedHashMap<String, RissSpecResponse.Encoded>();
        for (var spec : this.specs) {
            if (encoded.putIfAbsent(spec.name(), RissSpecResponse.Encoded.of(spec)) != null) {
                throw new IllegalStateException("Duplicate Riss spec '" + spec.name() + "'");
            }
        }
        this.documents = Map.copyOf(encoded);
        this.primaryDocument = resolvePrimaryDocument(this.specs, this.documents, properties.getPrimaryDocument());
    }

    @GetMapping(path = "/openapi", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> spec(
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding,
            HttpServletRequest request
    ) {
        if (specs.size() == 1) {
            return RissSpecResponse.json(documents.get(specs.getFirst().name()), ifNoneMatch, acceptEncoding);
        }
        return catalog(request, ifNoneMatch);
    }

    @GetMapping(path = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> openApiJson(
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding
    ) {
        if (primaryDocument == null) {
            return ResponseEntity.notFound().build();
        }
        return RissSpecResponse.json(primaryDocument, ifNoneMatch, acceptEncoding);
    }

    @GetMapping(path = "/openapi/ui", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> ui(
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            HttpServletRequest request
    ) {
        if (!properties.isUiEnabled()) {
            return ResponseEntity.notFound().build();
        }
        if (specs.size() == 1) {
            return ui(RissRequestPath.resolve(request, "/openapi"), ifNoneMatch);
        }
        return catalogUi(request, ifNoneMatch);
    }

    @GetMapping(path = "/openapi/{name}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> namedSpec(
            @PathVariable("name") String name,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding
    ) {
        if (specs.size() <= 1) {
            return ResponseEntity.notFound().build();
        }
        var document = documents.get(name);
        if (document == null) {
            return ResponseEntity.notFound().build();
        }
        return RissSpecResponse.json(document, ifNoneMatch, acceptEncoding);
    }

    @GetMapping(path = "/openapi/{name}/ui", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> namedUi(
            @PathVariable("name") String name,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            HttpServletRequest request
    ) {
        if (!properties.isUiEnabled() || specs.size() <= 1 || !documents.containsKey(name)) {
            return ResponseEntity.notFound().build();
        }
        return ui(RissRequestPath.resolve(request, "/openapi/" + name), ifNoneMatch);
    }

    private static RissSpecResponse.Encoded resolvePrimaryDocument(
            List<SpecSet> specs,
            Map<String, RissSpecResponse.Encoded> documents,
            String configuredName
    ) {
        if (configuredName != null && !configuredName.isBlank()) {
            var configured = documents.get(configuredName);
            if (configured == null) {
                throw new IllegalStateException("Unknown primary Riss spec '" + configuredName + "'");
            }
            return configured;
        }
        if (specs.size() == 1) {
            return documents.get(specs.getFirst().name());
        }
        return null;
    }

    private ResponseEntity<byte[]> ui(String specPath, String ifNoneMatch) {
        var path = specPath.getBytes(StandardCharsets.UTF_8);
        var body = new byte[UI_SIZE + path.length * (UI.length - 1)];
        var offset = 0;
        for (var index = 0; index < UI.length; index++) {
            if (index > 0) {
                System.arraycopy(path, 0, body, offset, path.length);
                offset += path.length;
            }
            System.arraycopy(UI[index], 0, body, offset, UI[index].length);
            offset += UI[index].length;
        }
        return RissSpecResponse.html(body, ifNoneMatch);
    }

    private ResponseEntity<byte[]> catalog(HttpServletRequest request, String ifNoneMatch) {
        var body = catalogBytes(specs, request);
        return RissSpecResponse.json(body, RissSpecResponse.etag(body), ifNoneMatch);
    }

    private static byte[] catalogBytes(List<SpecSet> specs, HttpServletRequest request) {
        var json = new StringBuilder("{\"specs\":[");
        for (var index = 0; index < specs.size(); index++) {
            if (index > 0) {
                json.append(',');
            }
            var spec = specs.get(index);
            var name = jsonEscape(spec.name());
            var specPath = jsonEscape(RissRequestPath.resolve(request, "/openapi/" + spec.name()));
            json.append("{\"name\":\"").append(name)
                    .append("\",\"json\":\"").append(specPath)
                    .append("\",\"ui\":\"").append(specPath)
                    .append("/ui\"}");
        }
        json.append("]}");
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    private ResponseEntity<byte[]> catalogUi(HttpServletRequest request, String ifNoneMatch) {
        var html = new StringBuilder("""
                <!doctype html><html lang="en"><meta charset="utf-8">
                <title>API documents</title>
                <body><h1>API documents</h1><ul>
                """);
        specs.forEach(spec -> {
            var name = escape(spec.name());
            var specPath = escape(RissRequestPath.resolve(request, "/openapi/" + spec.name()));
            html.append("<li><a href=\"").append(specPath)
                    .append("/ui\">")
                    .append(name)
                    .append("</a> · <a href=\"").append(specPath)
                    .append("\">JSON</a></li>");
        });
        html.append("</ul></body></html>");
        return RissSpecResponse.html(html.toString().getBytes(StandardCharsets.UTF_8), ifNoneMatch);
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static byte[][] loadUi() {
        try (InputStream in = RissController.class.getResourceAsStream("ui.html")) {
            if (in == null) {
                throw new IllegalStateException("Missing Riss UI resource");
            }
            return Arrays.stream(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\Q{{SPEC_PATH}}\\E", -1))
                    .map(part -> part.getBytes(StandardCharsets.UTF_8))
                    .toArray(byte[][]::new);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load Riss UI", exception);
        }
    }
}
