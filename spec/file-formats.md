# File Formats Specification

**Spec Version:** 1.0.0

Defines the JSON metadata formats and embedded document tags shared across all Aournal++ clients.

---

## 1. Folder Metadata (`.aoppfolder`)
Stored at `<Folder>/.aoppfolder` as UTF-8 JSON. Formal schema: [`schemas/aoppfolder.schema.json`](schemas/aoppfolder.schema.json).

| Field | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `role` | `string \| null` | Detected from folder name | Optional semantic role (e.g., `"emergency"`, `"import"` / legacy alias `"imported"`, `"audio"`). |
| `color` | `string \| null` | Role default or inherited | Hex color string. Writers **SHOULD** emit 6-digit uppercase `#RRGGBB` (e.g., `"#E06C75"`). Readers accepting 8-digit hex **MUST** interpret it as alpha-first `#AARRGGBB` (Android convention), **not** CSS `#RRGGBBAA`. |
| `emoji` | `string \| null` | `null` | Optional emoji icon; takes precedence over `icon` when present (writers remove `icon` when setting a non-blank `emoji`). |
| `icon` | `string \| null` | Role default (if no `emoji`) | Symbolic icon name (e.g., `"emergency"`, `"import"`, `"audio"`). |
| `excludeFromRecents` | `boolean` | `false` | Exclude documents inside this folder from recent-notes lists. Legacy alias `exclude_from_recents` **MUST** also be accepted on read (logical OR); writers setting `false` remove both keys. |
| `pinned` | `boolean` | `true` for `emergency`/`import`/`imported`, else `false` | Pin folder prominently in the folder list. |

**Sync behavior:** `.aoppfolder` files are classified as configuration files (semantic JSON diffing + Local-Authoritative Rule in [`config-sync.md`](config-sync.md)), while **remaining in their owning folder paths** rather than moving under `.config/`.

**Forward compatibility:** Clients **MUST** preserve unknown fields when updating `.aoppfolder`.

---

## 2. Trash Manifest (`.trash_manifest.json`)
Stored at `<NotesRoot>/.Trash/.trash_manifest.json` as a UTF-8 JSON object mapping each trash entry filename (key) to its original metadata. Formal schema: [`schemas/trash_manifest.schema.json`](schemas/trash_manifest.schema.json).

```json
{
  "1766820000000_Lecture1.xopp": {
    "path": "/absolute/path/to/Notes/Biology/Lecture1.xopp",
    "lastModified": 1766819000000
  }
}
```

- `path` (`string`): Original path prior to trashing. **MUST** be validated against `<NotesRoot>` before restoring (SEC-03). *(Note: current clients store an absolute OS path, which is only portable on the same device; if `syncTrash = true` syncs trash across devices/OSes, clients should treat unresolvable foreign paths safely and never resolve relative manifest paths against the process working directory.)*
- `lastModified` (`integer`): Original modification time in epoch milliseconds (`0` or omitted if unknown).
- **Legacy compatibility**: Readers **SHOULD** accept legacy plain-string values (`"<entryName>": "/original/path"`, treating `lastModified` as unknown) and ignore malformed/empty manifests gracefully rather than failing trash listing. Writers **MUST** emit the object form.

---

## 3. Device Metadata (`device_info.json`)
Stored at `<RemoteRoot>/.devices/<stable_device_uuid>/device_info.json`. Formal schema: [`schemas/device_info.schema.json`](schemas/device_info.schema.json).

| Field | Type | Required | Description |
| :--- | :--- | :---: | :--- |
| `deviceId` | `string` | Yes | Stable persistent UUID identifying the installation. |
| `deviceName` | `string` | Yes* | Human-readable display name (e.g., `"Lenovo Tab P12"` or `"Starlite 5"`). *Required for new writers; optional on read for legacy migration records. |
| `manufacturer` | `string` | No | Hardware manufacturer, if available. |
| `model` | `string` | No | Hardware model string, if available. |
| `osVersion` | `integer` | No | Legacy numeric OS version (used by older mobile clients; non-numeric OSes **MAY** set `0`). |
| `appVersion` | `string` | No | Client application version string. |
| `lastSyncedAtEpochMs` | `integer` | No | Last completed sync timestamp in Unix epoch milliseconds. |
| `platform` | `string` | No | Additive platform identifier (e.g., `"android"`, `"linux"`, `"macos"`, `"windows"`). |
| `osVersionString` | `string` | No | Additive human-readable OS version string (e.g., `"6.12"`, `"Windows 11"`). |
| `client` | `string` | No | Optional client identifier string (e.g., `"Aournal++"`). |
| `migratedAtEpochMs` | `integer` | No | Present when created by legacy `.config/` migration. |

> **Legacy migration note:** Legacy `.config/` migration writes `{ deviceId, migratedAtEpochMs, client }` and may omit `deviceName`. Readers **SHOULD** tolerate missing `deviceName` with a fallback display label.

---

## 4. `.xopp` Creator Fingerprint
Xournal++ documents are GZIP-compressed XML whose root `<xournal>` element carries a `creator="..."` attribute.

### 4.1 Writing Format
When attributing a save to a specific device, clients **SHOULD** format the root attribute as:
```text
creator="Xournal++ <version> (<deviceName>)"
```
Example: `creator="Xournal++ 1.3.8 (Starlite 5)"`.

### 4.2 Parsing Rules
Given a raw `creator` attribute string (trimmed), see [`fixtures/creator_fingerprints.json`](fixtures/creator_fingerprints.json):
1. Look for the first parenthesized segment matching `\((?:Device:\s*)?([^)]+)\)`.
   - If found, extract its trimmed inner group as `originDevice`, and strip that segment from the string to form `baseApp`.
   - Otherwise `originDevice` starts as `null` and `baseApp = trimmed`.
2. Normalize `originApp`:
   - If `baseApp` starts with `xournalpp` (case-insensitive): strip the prefix, trim to get `ver`. Label is `"Desktop Xournal++"` when `originDevice` is `null`, else `"Xournal++"`. Append `" <ver>"` if `ver` is non-empty.
   - Otherwise keep `baseApp` as-is.
3. If `originDevice` is still `null` and `originApp` starts with `"Desktop"`, default `originDevice` to `"Desktop PC"`.

> **Pending verification:** Exact prefix-stripping case handling and trailing-text behavior after `)` require further analysis against upstream Xournal++ default `creator` strings before tightening this rule.

---

## 5. Audio Recording Metadata (`.ogg` Vorbis Comments)
Associated audio recordings written as Ogg Vorbis (`.ogg`) **SHOULD** include the following standard Vorbis comment tags:

| Tag | Value | Purpose |
| :--- | :--- | :--- |
| `SOFTWARE` | `Aournal++` | Always written when encoding/tagging by an Aournal++ client (prevents repeated re-encoding). |
| `TITLE` | `<note-relative-path>` | Relative path of the associated note within `<NotesRoot>` (e.g., `Biology/Lecture1.xopp`), written when the active note path is known. |
| `COMMENT` | `<note-relative-path>` | Mirrors `TITLE` for compatibility with players/tools reading comments. Readers **SHOULD** also accept `DESCRIPTION` as an alias for `COMMENT`. |

Clients **MUST** use a normalized quality value in `[0.0, 1.0]` when encoding Vorbis VBR audio (lower values favor smaller size; higher values favor fidelity). Any `.ogg` file already carrying `SOFTWARE=Aournal++` **SHOULD NOT** be re-encoded automatically.
