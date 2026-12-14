# Riss

Riss compiles Spring MVC handlers and DTOs into AgentsAPI catalogs and request validators. Contract errors fail the build. The [MCP module](mcp/README.md) turns a catalog into tools that call the same HTTP endpoints.

See the [AgentsAPI 1 specification](AgentsAPI.md) for the HTTP format and design rationale. An agent can find a task, read one operation and fetch just the schemas it needs. Operation cards describe preconditions, effects, retries and outcomes. The application owns authentication and authorization.

Requires JDK 27. The MVC adapter targets Spring Framework 7 and Spring Boot 4.

## Use

```kotlin
plugins {
    kotlin("jvm")
    id("no.beint.riss") version "0.11.1"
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
@RissGlobalHeader(name = "X-Tenant-Id", type = "integer", format = "int32", scope = "tenant")
class PublicApiDocs
```

Load `SpecSets.required("public").agentsJson()` and pass the bytes to `AgentsApi`. The application chooses the routes and their access policy. See [publishing and discovery](AgentsAPI.md) for reader methods.

- Use `@AgentOperation` for reviewed guidance that cannot be inferred from a signature.
- Use `@ParameterObject` to flatten query parameters, `@Body` for request body documentation and `@RissIgnore` to exclude handlers.
- To generate validators alone, apply `no.beint.riss.validation`.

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
* `lintRequireAuthorization`: every operation (method or enclosing controller class) must carry an authorization annotation from `lintAuthorizationAnnotations` (default `org.springframework.security.access.prepost.PreAuthorize`, including meta-annotations up to depth 3) unless its path matches `lintPublicPaths`.

The baseline lists accepted violations, one key per line; text after ` #` is a comment. A key that no longer
violates a rule also fails the build, so the baseline only shrinks. A failing build writes the keys of the new
violations to `build/riss/lint-violations.txt`.

## Modules

- `model`: contract types shared by both writers
- `runtime`: `SpecSet` and compile-time annotations
- `compiler`: KSP processor. Emits deterministic compact JSON without runtime dependencies
- `spring`: MVC request validation
- `gradle-plugin`: build integration
- `mcp`: independent, dependency-free MCP compiler, runtime, HTTP and stdio transports
- `example`: Spring Boot application used as the integration test
