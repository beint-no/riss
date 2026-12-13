package no.beint.riss.spring;

import no.beint.riss.SpecSet;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RissControllerTest {
    private static final byte[] PUBLIC_JSON = "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"Public\"}}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PEPPOL_JSON = "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"Peppol\"}}".getBytes(StandardCharsets.UTF_8);

    @Test
    void agentsOnlyDocumentsAreExcludedFromOpenApi() throws Exception {
        SpecSet agentsOnly = () -> "private";
        var mvc = mvc(List.of(agentsOnly, spec("public", PUBLIC_JSON)));
        mvc.perform(get("/openapi")).andExpect(content().bytes(PUBLIC_JSON));
        mvc.perform(get("/openapi/private")).andExpect(status().isNotFound());
    }

    @Test
    void singleDocumentUsesRootPathsOnly() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON)));

        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PUBLIC_JSON));
        mvc.perform(get("/openapi.json").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PUBLIC_JSON));
        mvc.perform(get("/openapi/ui").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("const specPath = \"/openapi\";") || body.contains("id=\"token\"")) {
                        throw new AssertionError(body);
                    }
                });
        mvc.perform(get("/openapi/public").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
        mvc.perform(get("/openapi/public/ui").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound());
        for (var legacy : List.of("/v3/api-docs", "/api-docs", "/swagger-ui", "/swagger-ui.html")) {
            mvc.perform(get(legacy)).andExpect(status().isNotFound());
        }
    }

    @Test
    void singleDocumentUiPreservesServletContextPath() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON)));

        mvc.perform(get("/demo/openapi/ui").contextPath("/demo").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("const specPath = \"/demo/openapi\";")) {
                        throw new AssertionError(body);
                    }
                });
    }

    @Test
    void explorerPreservesEveryTemplateByteAcrossRequestPrefixes() throws Exception {
        String template;
        try (var resource = RissController.class.getResourceAsStream("ui.html")) {
            template = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
        var prefixes = Map.of(
                "", "",
                "/demo", "/demo",
                "/café", "/caf%C3%A9",
                "/caf%C3%A9", "/caf%C3%A9"
        );
        var single = new RissController(List.of(spec("public", PUBLIC_JSON)), new RissProperties());
        var multiple = new RissController(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)), new RissProperties());
        for (var prefix : prefixes.entrySet()) {
            var request = new MockHttpServletRequest();
            request.setContextPath(prefix.getKey());
            for (var endpoint : List.of("/openapi", "/openapi/public")) {
                var response = endpoint.equals("/openapi") ? single.ui(null, request) : multiple.namedUi("public", null, request);
                assertArrayEquals(
                        template.replace("{{SPEC_PATH}}", prefix.getValue() + endpoint).getBytes(StandardCharsets.UTF_8),
                        response.getBody()
                );
            }
        }
    }

    @Test
    void severalDocumentsUseNamedPaths() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)));

        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("\"name\":\"public\"") || !body.contains("\"json\":\"/openapi/public\"")
                            || !body.contains("\"name\":\"peppol\"") || !body.contains("\"ui\":\"/openapi/peppol/ui\"")) {
                        throw new AssertionError(body);
                    }
                });
        mvc.perform(get("/openapi/public").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PUBLIC_JSON));
        mvc.perform(get("/openapi/peppol").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PEPPOL_JSON));
        mvc.perform(get("/openapi/peppol/ui").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk());
        mvc.perform(get("/openapi/missing").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    void severalDocumentsPreserveServletContextPathInCatalogAndUi() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)));

        mvc.perform(get("/demo/openapi").contextPath("/demo").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("\"json\":\"/demo/openapi/public\"")
                            || !body.contains("\"ui\":\"/demo/openapi/peppol/ui\"")) {
                        throw new AssertionError(body);
                    }
                });
        mvc.perform(get("/demo/openapi/ui").contextPath("/demo").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("href=\"/demo/openapi/public/ui\"")
                            || !body.contains("href=\"/demo/openapi/peppol\"")) {
                        throw new AssertionError(body);
                    }
                });
        mvc.perform(get("/demo/openapi/public/ui").contextPath("/demo").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    var body = result.getResponse().getContentAsString();
                    if (!body.contains("const specPath = \"/demo/openapi/public\";")) {
                        throw new AssertionError(body);
                    }
                });
    }

    @Test
    void specReturnsNotModifiedWhenEtagMatches() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON)));
        var etag = mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);

        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void specIsServedGzippedWhenAccepted() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON)));

        var response = mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.ACCEPT_ENCODING, "br, gzip;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(result -> assertEquals("gzip", result.getResponse().getHeader(HttpHeaders.CONTENT_ENCODING)))
                .andExpect(result -> assertEquals(HttpHeaders.ACCEPT_ENCODING, result.getResponse().getHeader(HttpHeaders.VARY)))
                .andReturn()
                .getResponse();
        try (var in = new GZIPInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertArrayEquals(PUBLIC_JSON, in.readAllBytes());
        }
        var gzipEtag = response.getHeader(HttpHeaders.ETAG);
        var rawEtag = mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.ACCEPT_ENCODING, "gzip;q=0"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_ENCODING))
                .andExpect(content().bytes(PUBLIC_JSON))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);
        assertNotEquals(rawEtag, gzipEtag);

        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                        .header(HttpHeaders.IF_NONE_MATCH, gzipEtag))
                .andExpect(status().isNotModified());
        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                        .header(HttpHeaders.IF_NONE_MATCH, rawEtag))
                .andExpect(status().isOk());
    }

    @Test
    void explorerReturnsNotModifiedWhenEtagMatches() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON)));
        var etag = mvc.perform(get("/openapi/ui").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);

        mvc.perform(get("/openapi/ui").accept(MediaType.TEXT_HTML).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        mvc.perform(get("/demo/openapi/ui").contextPath("/demo").accept(MediaType.TEXT_HTML).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk());
    }

    @Test
    void explorerHandlesNullableRefsAndMultipartCurl() throws Exception {
        String template;
        try (var resource = RissController.class.getResourceAsStream("ui.html")) {
            template = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (!template.contains("prop.anyOf") || !template.contains("body.type === \"multipart/form-data\"")) {
            throw new AssertionError("Expected ui.html to expand nullable refs and format multipart curl");
        }
    }

    @Test
    void uiCanBeDisabled() throws Exception {
        var properties = new RissProperties();
        properties.setUiEnabled(false);
        var mvc = MockMvcBuilders.standaloneSetup(new RissController(List.of(spec("public", PUBLIC_JSON)), properties)).build();

        mvc.perform(get("/openapi").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
        mvc.perform(get("/openapi.json").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
        mvc.perform(get("/openapi/ui").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound());
    }

    @Test
    void openApiJsonServesConfiguredPrimaryDocumentForMultipleSpecs() throws Exception {
        var properties = new RissProperties();
        properties.setPrimaryDocument("public");
        var mvc = MockMvcBuilders.standaloneSetup(
                new RissController(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)), properties)
        ).build();

        var etag = mvc.perform(get("/openapi/public").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);
        mvc.perform(get("/openapi.json").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PUBLIC_JSON))
                .andExpect(result -> assertEquals(etag, result.getResponse().getHeader(HttpHeaders.ETAG)));
        mvc.perform(get("/openapi.json").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void openApiJsonReturnsNotFoundForMultipleSpecsWithoutPrimaryDocument() throws Exception {
        var mvc = mvc(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)));

        mvc.perform(get("/openapi.json").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownPrimaryDocumentFailsFastAtStartup() {
        var properties = new RissProperties();
        properties.setPrimaryDocument("missing");
        assertThrows(
                IllegalStateException.class,
                () -> new RissController(List.of(spec("public", PUBLIC_JSON), spec("peppol", PEPPOL_JSON)), properties)
        );
    }

    @Test
    void duplicateSpecNameFailsFastAtStartup() {
        assertThrows(
                IllegalStateException.class,
                () -> new RissController(List.of(spec("public", PUBLIC_JSON), spec("public", PEPPOL_JSON)), new RissProperties())
        );
    }

    private static MockMvc mvc(List<SpecSet> specs) {
        return MockMvcBuilders.standaloneSetup(new RissController(specs, new RissProperties())).build();
    }

    private static SpecSet spec(String name, byte[] json) {
        return new SpecSet() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public byte[] json() {
                return json;
            }
        };
    }
}
