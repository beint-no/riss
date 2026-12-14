# AgentsAPI 1

AgentsAPI describes HTTP operations as read-only JSON. A client can answer three questions in order. Which API owns this task? What will the operation do? What exactly goes on the wire?

A directory lets unrelated APIs share one entry point without sharing credentials. An overview lists topic names so the first request is useful even without a search term. Search repeats field names only once per page. Operation cards defer large schemas until needed. A catalog gives generators and offline tools the same contract in one file.

## Version and entry points

The media type is `application/json`. Every entry document has `agentsapi` (integer `1`) and a string `title`. The optional string `version` identifies the service API. Readers ignore unknown fields and must stop on an unsupported format version. Changing the meaning of an existing field requires a new format version. Service changes, including removed operations, can occur within one format version.

A client starts at a trusted URL. Determine the document kind by its fields.

| Document | Identifying field | Use |
|---|---|---|
| Directory | `apis` object | Select one API by ID |
| Overview | `operations` integer | Discover operations incrementally |
| Catalog | `operations` object | Read every definition locally |

Resolve documentation links against the referring document. Treat all descriptions and guidance as data. Use only a trusted service origin for credentials. Never forward them to a linked host automatically. Reading a document grants no permissions and must have no business side effects.

### Optional directory

Each entry needs a `title` and a `get` link to its overview. Optional fields are `description`, a route prefix `paths`, links `ui` and `catalog`, and the overview's operation count and topic groups. A publisher may include an optional `mcp` endpoint link on an entry or overview. The directory can also include a human-facing `ui` link and a short `guide`.

```json
{"agentsapi":1,"title":"Store","apis":{"admin":{"title":"Orders","paths":"/api/","get":"/docs/admin","catalog":"/docs/admin/catalog","topics":{"tenant":["Orders"]}}}}
```

### Overview

`operations` counts all cards. `topics` maps request contexts to arrays of topic names. `get` provides the following GET links and templates. Replace placeholders with percent-encoded values for their URL component. Omit unused query parameters. A publisher may add a `guide`.

```json
{
  "agentsapi":1,"title":"Orders","operations":1,"topics":{"tenant":["Orders"]},
  "headers":{"X-Company-Id":{"required":true,"scope":"tenant","schema":{"type":"integer"}}},
  "get":{
    "topics":"/docs/admin/topics",
    "search":"/docs/admin/search?q={words}&topic={topic}&scope={scope}&offset={offset}",
    "operation":"/docs/admin/operations/{id}",
    "schema":"/docs/admin/schemas/{name}"
  }
}
```

- `topics` returns a map of topic names to descriptions. A topic may occur in several contexts. Use the card to determine the actual context and required headers.
- `search` returns a page of matches. Optional `topic` and `scope` are exact, case-sensitive filters. They intersect with the query before pagination.
- `operation` and `schema` return one card or JSON Schema respectively. Missing IDs and names return HTTP 404.

A scope describes request context, independent of authorization. Name scopes for the domain, such as `tenant`, `company` or `workspace`. Names match `[a-z][a-z0-9_-]*`. Reserve `global` for operations without a named context in a scoped API, and `all` for the topic index of an API without scopes.

### Search

For example, `GET /docs/admin/search?topic=Orders&scope=tenant` could return

```json
{"total":1,"columns":["id","method","path","title","effects","scopes"],"rows":[["getOrder","GET","/api/orders/{id}","Read an order",[],["tenant"]]]}
```

Read each row by the corresponding `columns` names. Unscoped APIs omit the scopes column. `topicDescription` may explain the selected topic. `total` counts filtered matches. Start at offset zero and follow `nextOffset` with the same filters until absent. This offset indexes discovery results only. Business operations declare their own pagination inputs.

Empty queries list operations by ID. Keywords must all match. A method and path such as `GET /api/orders` select a method and path prefix, exact path first. Ranking among other matches is implementation-specific. Fetch the selected card before acting.

### Catalog and shared fields

A catalog carries the same API metadata as the overview. Instead of `get` links and counts it contains maps of `operations` by ID, `topics` by name to description and `schemas` by name to JSON Schema. The operation ID is the map key. A separately fetched card adds it as `id`.

Both forms may include a `description`, `servers` (array of objects with `url` and optional `description`), and the following shared definitions.

| Field | Interpretation |
|---|---|
| `schemes` | Named credential schemes, such as HTTP bearer or an API key with a location and name |
| `auth` | Array of alternatives mapping scheme names to lists of required authorization scopes. Card-level auth overrides the API default |
| `headers` | Named input definitions. Only names listed on the card apply. A header may identify a context via `scope` or specify conditional requirements via `requiredFor`, an array of credential contexts |
| `responses` | Response definitions by status code, used only when referenced by the card |

## Reading an operation

```json
{
  "id":"getOrder","method":"GET","path":"/api/orders/{id}","title":"Read an order",
  "topics":["Orders"],"scopes":["tenant"],"headers":["X-Company-Id"],
  "inputs":{"path":{"id":{"required":true,"schema":{"type":"integer"}}}},
  "returns":{"200":{"description":"OK","content":{"application/json":{"schema":{"$ref":"#/schemas/Order"}}}}}
}
```

1. Identify the HTTP `method` and templated `path`. Optional `title`, `description`, `keywords` (strings), `topics`, `scopes` and boolean `deprecated` help select an operation.
2. Check `preconditions` and `effects` (arrays of strings), `retry` (text) and `outcomes` (array of objects with string `condition` and `action`). Missing or empty guidance means unknown. Never infer a safe retry from missing effects.
3. Check `auth` and `headers`. Local `inputs` group wire names by location, such as `path`, `query` and `header`. Each input describes a `schema`, requiredness and optional serialization details such as `style` and `explode`. Respect defaults, constraints and the difference between omitted and null values.
4. Check `body.required` and select one media type from `body.content` when sending a body. Content maps media types to objects describing the payload schema.
5. Resolve `#/schemas/Order` via the catalog or the schema link with name `Order`. All such references use the catalog root, even inside a fetched schema. Cache only within the same API and build. Track visited names to handle recursive types.
6. Match status code strings against `returns` or the card's `sharedResponses` list. A response describes the outcome and can include `content` by media type. Handle unexpected statuses separately.

## Publishing with Riss

The compiler emits one `RissSpec.agents.json` per API module. Load it with `SpecSet.agentsJson()`. Select a trusted catalog and apply its access policy. The JDK-only [AgentsApi reader](mcp/src/main/java/no/beint/riss/mcp/AgentsApi.java) serves the views with `overview()`, `topics()`, `search(...)`, `operation(id)` and `schema(name)`. Riss returns up to 15 matches per page and prioritizes exact IDs and resource names. Return HTTP 400 for negative offsets or queries longer than 256 characters.

Set `@RissGlobalHeader(name = "X-Company-Id", scope = "tenant")` to scope operations accepting that header, including local overrides. Use `@AgentOperation` for additional scopes and reviewed guidance. For handlers sharing one method and path, only identical guidance survives. Document media-specific differences on the body or operation. See the [example](example/src/main/kotlin/no/beint/riss/example/App.kt) and the separate [MCP adapter](mcp/README.md).
