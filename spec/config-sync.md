# Configuration Synchronization Specification

**Spec Version:** 1.0.0

Defines device-isolated configuration backup, the `.config/` allowlist, semantic diff suppression, and the local-authoritative deletion guard.

---

## 1. Device Isolation
Configuration backups are stored per installation under:
```text
<RemoteRoot>/.devices/<stable_device_uuid>/
├── device_info.json
└── .config/
    └── ...
```
Each client installation generates a persistent UUID (`deviceId`) and writes only to its own directory. Reading another device's directory is allowed for inspection, import, or onboarding, but clients **MUST NOT** silently overwrite another device's configuration.

---

## 2. Structured `.config/` Allowlist
Arbitrary files inside `.config/` are **NOT** treated as sync items. Valid relative paths under `.config/` are:

1. **Root-level files** (case-insensitive basename):
   - `app_settings.json` *(schema: [`schemas/prefs_bundle.schema.json`](schemas/prefs_bundle.schema.json))*
   - `x11_prefs.json` *(platform-scoped; non-applicable clients preserve without applying; schema: [`schemas/prefs_bundle.schema.json`](schemas/prefs_bundle.schema.json))*
   - `backup_prefs.json` *(schema: [`schemas/prefs_bundle.schema.json`](schemas/prefs_bundle.schema.json))*
   - `document_hub_prefs.json` *(schema: [`schemas/prefs_bundle.schema.json`](schemas/prefs_bundle.schema.json))*
   - `exclusion_filter.json`
   - `sync_mappings.json`
   - `palette.gpl`
2. **Xournal++ configuration (`xournalpp/`)**:
   - Direct children with extension `.xml`, `.ini`, `.gpl`, or `.lua`
   - `xournalpp/palettes/*.gpl`
   - `xournalpp/plugins/*.lua`
   - `xournalpp/plugins/<plugin_name>/*.lua`
3. **Desktop toolkit / WM entries** *(platform-scoped; preserve on remote when not applicable locally)*:
   - `openbox/*.xml`
   - `gtk-3.0/settings.ini`
   - `gtk-3.0/bookmarks`

Any path containing a `..` traversal segment or exceeding the documented segment depth **MUST** be rejected. Directory names under `.config/` (`xournalpp`, `palettes`, `plugins`, `openbox`, `gtk-3.0`) and exact filenames (`settings.ini`, `bookmarks`) are case-sensitive in the reference implementation; root-level filenames and extensions are matched case-insensitively.

> **Note:** In the reference implementation, `xournalpp/plugins/...` and `openbox/...` allowlist checks are matched after finding `/.config/` inside a path, and `..` is currently checked as a substring rather than per path segment. Compliant implementations **SHOULD** anchor paths to a leading `.config/` root and reject `..` only as a full path segment.

---

## 3. Known Config File Classification
A file is classified as a configuration file if its relative path matches the allowlist above OR its basename (case-insensitive) is one of:
`x11_prefs.json`, `app_settings.json`, `backup_prefs.json`, `document_hub_prefs.json`, `exclusion_filter.json`, `settings.xml`, `settings.ini`, `sync_mappings.json`, `.aoppfolder`.

Note that `.aoppfolder` lives inside its owning folder (e.g., `Notes/Biology/.aoppfolder`), **not** under `.config/`.

---

## 4. Two-Stage Semantic Conflict Verification
To avoid false conflicts caused by formatting differences (key reordering, indentation, trailing whitespace, or line endings):
1. **Stage 1 (Metadata)**: If $S_L \neq S_B$ and $S_R \neq S_B$, flag as candidate conflict.
2. **Stage 2 (Semantic Diff)**: For config and text formats (`.txt`, `.text`, `.md`, `.markdown`, `.mdown`, `.mkdn`, `.mkd`, `.json`, `.xml`, `.ini`, `.conf`, `.cfg`, `.properties`, `.yaml`, `.yml`, `.toml`, `.csv`, `.tsv`, `.log`, `.gpl`, `.html`, `.htm`, `.svg`, `.css`, `.js`, `.ts`, `.py`, `.sh`, `.bash`, `.lua`, `.tex`, `.bib`, `.rst`, `.org`), download remote to transient cache and compare semantically:
   - **`.json` (and `.aoppfolder`)**: Recursive structural equality (object key order, whitespace, and indentation ignored; array order significant; JSON types strict so `null != "null"`, `true != "true"`, `1 != "1"`; JSON numbers compared numerically as floating-point values, including top-level primitives and arrays). If JSON parsing fails, fall back to the trimmed non-empty line comparison below.
   - **`.xml`, `.ini`, and other text formats**: Compare lines after trimming leading/trailing whitespace and discarding blank lines (line-ending differences ignored).
3. If zero semantic differences remain, suppress the conflict, upload/overwrite 0 bytes (no conflict transfer beyond the transient comparison download), and align $S_B$ with `syncStatus = IN_SYNC`.

---

## 5. Local-Authoritative Config Rule (Remote Deletion Guard)
Because configuration files represent active local state (device preferences or folder metadata), a missing remote copy **MUST NOT** delete the local copy. When `local != null` and the file is classified as config:
- State `05` (`REMOTE_DELETION`) **MUST** be reclassified to `CLEAN_LOCAL_MOD` (re-upload local copy and update $S_B$).
- State `10` (`MOD_DELETE_CONFLICT`) **MUST** be reclassified to `CLEAN_LOCAL_MOD` (re-upload local copy without raising a conflict prompt).

States `08` (`TRUE_CONFLICT`) and `12` (`INITIAL_COLLISION`) still undergo semantic diffing and interactive conflict resolution when a differing remote copy exists.
