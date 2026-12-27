# Aournal++ Interoperability Specification

This directory defines the **platform- and language-agnostic** behavioral contract for all Aournal++ clients. Any compliant client—mobile, desktop, or command-line—**MUST** follow these rules so notes, metadata, trash, and cloud backups interoperate cleanly without data loss or format drift.

## Scope & Ownership Boundary
- **Inside `spec/`**: Normative behavior (`MUST`, `SHOULD`, `MAY`), on-disk and remote layouts, JSON Schemas, forward-compatibility rules, and golden test vectors.
- **Outside `spec/`**: Platform-specific implementation details (UI toolkits, storage APIs, background schedulers, OS keyrings, IPC transports, language bindings). Those belong in each client's own architecture documentation.

## Contents
| Path | Purpose |
| :--- | :--- |
| [`VERSION`](VERSION) | Current semantic version of this specification |
| [`CHANGELOG.md`](CHANGELOG.md) | History of contract changes |
| [`workspace.md`](workspace.md) | Notes workspace layout, folder roles, inheritance, trash, and file-name templates |
| [`file-formats.md`](file-formats.md) | `.aoppfolder`, `.trash_manifest.json`, `.xopp` creator tags, and `.ogg` audio tags |
| [`sync.md`](sync.md) | Three-way reconciliation, tombstones, deletion policies, circuit breaker, multi-endpoint symmetry, account keys, and exclusions |
| [`config-sync.md`](config-sync.md) | Device-isolated `.devices/<uuid>/` layout, allowlist, semantic diffing, and local-authoritative rules |
| [`schemas/`](schemas/) | Formal JSON Schemas (Draft 2020-12) |
| [`fixtures/`](fixtures/) | Pure input/expected-output test vectors executable by any client's test suite |

## Cross-Version Compatibility Rules
1. **Preserve unknown JSON fields**: When reading and re-writing a JSON document defined here (such as `.aoppfolder`, `device_info.json`, or `sync_mappings.json`), clients **MUST** preserve unrecognized keys rather than dropping them.
2. **Preserve unknown platform-scoped config files**: When synchronizing a device's `.config/` tree, a client **MUST NOT** delete remote files belonging to another platform's allowlist entry that it does not recognize locally.
3. **Canonical path confinement**: Every relative path processed from a manifest, remote listing, archive, or user template **MUST** resolve strictly inside its designated root directory. Path traversal (`..`), absolute-path overrides, and escaping symlinks **MUST** be rejected.
4. **Hardened XML parsing**: Whenever parsing `.xopp`, `.xml`, or WebDAV multistatus documents, clients **MUST** disable DTD processing and external entity expansion.
5. **Pin by version/tag**: Client repositories consuming this specification **SHOULD** pin a specific git tag or commit and run all vectors under `fixtures/` in automated tests.
