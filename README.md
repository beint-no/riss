# Riss

Riss compiles JVM APIs for agents and HTTP clients.

[AgentsAPI](AgentsAPI.md) supports task search, operation cards, explicit side effects,
preconditions, retry guidance and on-demand schemas. Enable it with `@RissDocument(agents = true, ...)`.

Its OpenAPI compiler turns a Spring MVC API into an OpenAPI 3.1 JSON document. A public-contract
mistake fails the application build. The runtime serves the compiled bytes and a
small HTML explorer. It does not ship Swagger UI, Scalar, swagger-core, or Jackson 2.

The name is Norwegian *riss*: an outline.

Riss requires JDK 27. Its MVC adapter targets Spring Framework 7 and Spring Boot 4.
A process without Spring can load the compiled `SpecSet` through the service loader.

The independent [MCP module](mcp/README.md) compiles AgentsAPI or OpenAPI into a tools
server using only the JDK. It reuses the existing API contract and calls the existing
HTTP endpoints, preserving application authentication and validation. OpenAPI users
do not acquire MCP dependencies, processing, endpoints, or configuration.

## Use

```kotlin
plugins {
    kotlin("jvm")
    id("no.beint.riss") version "0.9.0"
}
```

Declare document metadata on a dedicated type. That type is the source of truth for
scan packages, paths, and document name. Use source annotations from `no.beint.riss.doc` on controllers and DTOs.

```kotlin
@RissDocument(
    name = "public",
    title = "Example API",
    version = "v1",
    scanPackages = ["no.example.api"],
    paths = ["/api/**"],
    security = ["bearer-token"],
)
@RissSecurityScheme(name = "bearer-token", bearerFormat = "JWT")
@RissServer(url = "https://api.example.com", description = "Production")
@RissGlobalHeader(name = "X-Tenant-Id", type = "integer", format = "int32")
class PublicApiDocs
```

The compiled document is served at `GET /openapi` and `GET /openapi.json`. The explorer is at `GET /openapi/ui`.
Those paths are fixed. Do not configure a custom prefix. JSON endpoints include an `ETag` and are
served gzip-encoded when the client accepts it; both representations are encoded once at startup.

If an application compiles more than one document, `/openapi` lists them and each
document is served at `/openapi/{name}` and `/openapi/{name}/ui`. A single document
does not get a second URL from its name. For multi-document applications, configure
`riss.primary-document` to select which document `/openapi.json` serves (otherwise
`/openapi.json` returns `404`):

```yaml
riss:
  primary-document: public
```

`Any`, `Object` and `JsonNode` as nested fields become unconstrained JSON. Using them as the
request or response root fails the build. Generic types keep their type arguments, so
`Page<Invoice>` and `Page<User>` are different schemas.

YAML is not a supported encoding. The JSON is minified. Agents should read `/openapi`
or `/openapi.json` when the application publishes one document. For multiple documents,
`/openapi` is a catalog and agents should follow the `json` URL for the document they need.

## Lint

Naming and shape rules run on the assembled document in the same compiler pass. A violation fails the build, so
an API convention holds without review. Every rule is off until configured:

```kotlin
riss {
    lintBannedNames.set(mapOf("keyword" to "query", "currency" to "currencyCode"))
    lintBannedSchemaSuffixes.set(listOf("Request", "Response"))
    lintEnumPattern.set("[a-z0-9]+(_[a-z0-9]+)*")
    lintFormatBySuffix.set(mapOf("At" to "date-time", "Date" to "date"))
    lintPageSchemaPrefix.set("ApiPageRes")
    lintBaseline.set(layout.projectDirectory.file("api-lint-baseline.txt"))
}
```

* `lintBannedNames`: a query parameter or schema property must not use a banned name; the error names the one to use.
* `lintBannedNamePatterns`: the same for names matching a regular expression, such as `is[A-Z].*`; the value is the advice.
* `lintBannedSchemaSuffixes`: component schema names must not end in these.
* `lintEnumPattern`: every enum value must match.
* `lintFormatBySuffix`: a name ending in the suffix must have that format.
* `lintPageSchemaPrefix`: an operation taking `page` must also take `pageSize` and return a schema with this prefix.
* `lintRequireValidRequestBody`: every `@RequestBody` parameter of a structured DTO type (or collection of structured DTOs) must carry `@Valid` (also configurable on the standalone validation plugin via `rissValidation { requireValidRequestBody.set(true) }`).
* `lintRequireAuthorization`: every OpenAPI operation (method or enclosing controller class) must carry an authorization annotation from `lintAuthorizationAnnotations` (default `org.springframework.security.access.prepost.PreAuthorize`, including meta-annotations up to depth 3) unless its path matches `lintPublicPaths`.

The baseline lists accepted violations, one key per line; text after ` #` is a comment. A key that no longer
violates a rule also fails the build, so the baseline only shrinks. A failing build writes the keys of the new
violations to `build/riss/lint-violations.txt`.

## Modules

- `model`: OpenAPI 3.1 types
- `runtime`: `SpecSet` and compile-time annotations
- `compiler`: KSP processor. Emits deterministic compact JSON without runtime dependencies
- `spring`: JSON and UI endpoints
- `gradle-plugin`: build integration
- `mcp`: independent, dependency-free MCP compiler, runtime, HTTP and stdio transports
- `example`: Spring Boot application used as the integration test

## Upgrading to 0.9

Riss now owns its documentation annotations. Replace Swagger imports for `Operation`, `Parameter`, `Schema`, `Tag`, `ApiResponse` and related types with `no.beint.riss.doc`. Use `Body` for request body documentation and `RissIgnore` for exclusions. Declare document metadata and security on the document type with the Riss annotations. The plugin no longer supplies or reads Swagger annotations. Review the generated catalog when migrating. Documentation annotations have source retention and do not enforce validation or authorization.

Use `@RissDocument(agents = true, openApi = false, ...)` to produce just AgentsAPI. Set `riss.openapi-enabled=false` in Spring Boot to omit the bundled OpenAPI routes and UI while retaining validation. See [AgentsAPI](AgentsAPI.md) for discovery and MCP.
