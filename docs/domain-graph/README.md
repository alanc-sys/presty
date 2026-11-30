# Presty Domain Graph

This directory maintains Presty's **Domain Knowledge Graph** as versioned Markdown + YAML frontmatter (`Graph-as-Code`).

- **Visual navigation:** Open `docs/domain-graph/` as a vault in **Obsidian** or with **Foam (VS Code)** to explore domain nodes and cross-domain edges interactively.
- **Automated integrity:** `DomainGraphIntegrityTest` runs in `mvn verify` and CI to guarantee:
  - Every node declares valid metadata (`id`, `type`, `owner_package`, `connects_to`, `invariants`).
  - Every edge in `connects_to` points to an existing node in `docs/domain-graph/`.
  - Every `owner_package` exists in `src/main/java/`.
  - Every class listed in `code_refs` exists on the compiled classpath (preventing documentation drift).

## Node Schema

```yaml
---
id: <module-id>
type: domain
status: planned | in_progress | implemented
owner_package: com.presty.<module>
connects_to:
  - <other-module-id>
endpoints:
  - "METHOD /api/v1/..."
invariants:
  - "Non-negotiable domain or technical rule"
code_refs:
  - com.presty.<module>.SomeImplementedClass
---
```
