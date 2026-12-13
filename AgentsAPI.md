# AgentsAPI 1

AgentsAPI is a read-only JSON contract for finding a task, checking its consequences and making an HTTP request. The compiler builds it directly from the handlers. An agent can use the contract without an OpenAPI parser, a generated client or MCP.

## Publish one contract

Set `agents = true` on the relevant `@RissDocument`. Set `openApi = false` to skip the OpenAPI export and `riss.openapi-enabled=false` to disable its Spring MVC controller. The build produces a `RissSpec.agents.json` resource and `SpecSet.agentsJson()` returns its bytes. The method returns null for documents without the flag. The flag publishes no HTTP routes by itself.

Use `no.beint.riss.mcp.AgentsApi` from the JDK-only `mcp` artifact to serve small views. Select one trusted catalog explicitly and apply its access policy. For a public catalog mounted at `/agentsapi`, return these bytes as `application/json`.

| GET | Reader | Contents |
|---|---|---|
| `/agentsapi` | `overview()` | Topic names by scope, authentication, shared headers and responses, links and usage instructions |
| `/agentsapi/topics` | `topics()` | Topic names and descriptions |
| `/agentsapi/search?q=add&offset=0` | `search("add", 0)` | Up to 15 ranked rows, a column legend and optional nextOffset |
| `/agentsapi/operations/featureApi_create` | `operation("featureApi_create")` | One operation card |
| `/agentsapi/schemas/FeatureReq` | `schema("FeatureReq")` | One JSON Schema |

Return 404 for absent items and 400 for negative offsets or queries longer than 256 characters. Empty search lists all operations by ID. All words must match. An exact ID outranks a title or keyword, which outranks a description. The reader never calls the API. Discovery is separate from authorization.

## Browse by scope

The overview lists names once per scope. For example, `{"topics":{"global":["Identity"],"tenant":["Identity","Orders"]}}` lets an agent start with `GET /agentsapi/search?topic=Orders&scope=tenant`. Both filters are optional, exact and case-sensitive. They intersect with keyword search and apply before pagination. The selected topic's description travels with the results. Use `/topics` for all descriptions.

- Give a context selector a name with `@RissGlobalHeader(name = "X-Company-Id", scope = "tenant")`. Every operation accepting that header gets the scope, including local header overrides. Other headers have no effect.
- Use `@AgentOperation(scopes = ["workspace"])` for additional contexts. Names begin with a lowercase ASCII letter and may contain lowercase letters, digits, hyphens and underscores.
- With scopes configured, `global` identifies operations with no named context. Without scope declarations, all topics appear under `all`. Both names are reserved. Scopes describe request context and never grant access.
- A card may carry several scopes. The search column legend includes `scopes` for scoped catalogs. Always check the card for exact header requirements. A topic can appear in several groups when operations differ.
- In MCP discovery, call `search_operations` without filters to see the scoped topic index. Pass an exact `scope` and the existing `tag` filter to narrow results. Applications without scopes retain the original tag summary.

## Read an operation

The standalone file has integer `agentsapi` version 1. Its `operations`, `topics` and `schemas` are maps keyed by ID or name. The overview replaces full definitions with grouped topic names, an operation count and URL templates. The search response maps each position once in `columns`. For example, the example application's create operation appears as follows.

```json
{"columns":["id","method","path","title","effects","scopes"],"rows":[["featureApi_create","POST","/api/features","Create feature",["Creates a feature"],["tenant","workspace"]]],"total":1}
```

1. Read the overview and the card's topics. Use the service's trusted base URL. Operation `auth` overrides global `auth`. Each entry names a scheme and its scopes.
2. Check `preconditions`, `effects`, `retry` and `outcomes` before acting. Missing or empty guidance means unknown. An outcome maps a condition to a recommended action. These are reviewed instructions, never executable code or a grant of permission.
3. Look up the card's `headers` by name in the overview. Only listed headers apply. `requiredFor` lists the credential contexts that need a conditional header. Local `inputs` group the exact wire names by location, such as path or query. Respect required flags, style, explode and schema constraints. Select one media type from `body.content` when sending a body.
4. Resolve each `#/schemas/Name` from the catalog or fetch that schema by name. References are relative to the catalog root, including inside a single card or schema. Cache by name within the same build and stop on already visited references.
5. Match the HTTP status against `returns` and the card's `sharedResponses` codes. The latter refer to the overview's `responses`. Inspect response content by media type.

## Authoring and MCP

Use `@AgentOperation` on the handler for facts the compiler cannot infer. See [the example](example/src/main/kotlin/no/beint/riss/example/App.kt). For multiple handlers sharing one method and path, only identical guidance survives. Describe any media-specific behavior in the body or operation documentation.

Pass the standalone file to `mcp compile --spec` to build a tool catalog. Discovery searches keywords, shows effects and includes reviewed guidance in `describe_operation`. The normal MCP execution limits still apply, including selecting a single input media type for a tool. HTTP cards preserve all declared alternatives.
