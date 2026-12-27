# Synchronization Specification

**Spec Version:** 1.0.0

Defines the platform-agnostic bidirectional synchronization contract: remote layout, provider identifiers, exclusion rules, tombstone lifecycle, deterministic three-way reconciliation, deletion safeguards, and multi-endpoint symmetry.

---

## 1. Core Principles
1. **No "Primary Cloud"**: The local workspace is the single local hub. Every configured remote endpoint is an independent pairwise peer keyed by `(serviceId, scope, relativePath)`. Changes naturally propagate across remotes through local storage.
2. **Offline-First & Zero Silent Data Loss**: Concurrent edits **MUST NOT** silently overwrite local or remote content.
3. **Deterministic 3-Way Reconciliation**: Compare current local state ($S_L$), persisted base state ($S_B$), and current remote state ($S_R$).
4. **Explicit Tombstones**: Deletions are persisted explicitly so deleted files are never mistakenly resurrected.

---

## 2. Remote Storage Topology
```text
<RemoteRoot>/                              # Default: "Aournalpp" when no base path is set
├── Notes/                                # Scope: "notes" (mirrors <NotesRoot>/)
│   ├── <Folder>/
│   │   ├── .aoppfolder                   # Classified as config, stays in folder
│   │   └── Lecture1.xopp
│   └── Emergency Saves/
├── .devices/
│   └── <stable_device_uuid>/             # Scope: "config" (device-isolated)
│       ├── device_info.json
│       └── .config/...                   # See config-sync.md
├── .trash/                               # Optional remote quarantine (see note below)
└── <CustomMappingTarget>/                # Scope: "custom_<mappingId>" (relative to provider root)
```

> **Note (known legacy naming & placement differences):** Local trash uses `.Trash/` with `.trash_manifest.json` (see [`workspace.md`](workspace.md)). On generic remote providers (WebDAV/Nextcloud/SFTP/FTP/SMB3), the reference implementation currently writes remote quarantine to `.trash/<yyyy-MM-dd_HHmmss>/<fileName>` at the **provider root** (not inside `<RemoteRoot>/`). Google Drive uses Drive's native `trashed: true` flag instead of `.trash/`. Both `.Trash/` and `.trash/` are intended to be excluded from normal note sync unless `syncTrash` is enabled.

---

## 3. Supported Provider Types & Account Keys
| Provider Enum | `id` | Default Port | Default Scheme |
| :--- | :--- | :---: | :--- |
| `GOOGLE_DRIVE` | `gdrive` | *(null)* | `https` |
| `NEXTCLOUD` | `nextcloud` | `443` | `https` |
| `WEBDAV` | `webdav` | `443` | `https` |
| `SFTP` | `sftp` | `22` | `sftp` |
| `FTP` | `ftp` | `21` | `ftp` |
| `SMB3` | `smb3` | `445` | `smb` |

### 3.1 Deterministic Account Key Normalization
To prevent duplicate registrations of the same remote account, clients **MUST** compute account keys as follows (all trimmed and lowercased; trailing `/` stripped from `serverUrl`):
- `GOOGLE_DRIVE`: `"gdrive::<accountIdentifier || username || name>"` *(note: falling back to editable `name` means renaming an unnamed Drive registration changes its account key)*
- `NEXTCLOUD`, `WEBDAV`: `"<id>::<serverUrl>::<username>"` *(default port `:443` is not normalized/stripped)*
- `SFTP`, `FTP`: `"<id>::<host>:<port>::<username>"`
- `SMB3`: `"smb3::<host>:<port>/<shareName>::<username>"`

Golden vectors: [`fixtures/account_keys.json`](fixtures/account_keys.json).

---

## 4. Exclusion Filter Contract
Formal schema: [`schemas/exclusion_filter.schema.json`](schemas/exclusion_filter.schema.json).

Default exclusion rules when `skipDefaultTransient = true`:
- **Default transient exclusions**:
  - Basename suffixes (case-insensitive): `.autosave.xopp`, `.xopp~`, `.tmp`, `.swp`, `.sock`.
  - Exact basenames: `.X0-lock`, `.X11-unix`, `bootstrap_installed.ver`.
  - Basename prefix: `quarantined_emergencysave.xopp`.
  - Hidden dot-files (basename starting with `.`), except exact `.aoppfolder`.
- **Default regex patterns** (matched case-insensitively with substring `find()` against both basename and full path):
  - `^\..*\.autosave\.xopp$`
  - `^\..*\.xopp~$`
  - `^\.X0-lock$`
  - `^\.X11-unix$`
  - `^bootstrap_installed\.ver$`
- **Default excluded extensions** (lowercase, no dot): `sock`, `swp`, `tmp`, `cache`, `log`.
- **Default scope extension allowlists** (when `includedExtensions` is `null`; `.aoppfolder` metadata files are always permitted; `gtk-3.0/bookmarks` is extensionless and **MUST** also be permitted by the `.config/` allowlist):
  - `notes`: `xopp`, `xoj`, `pdf`, `aoppfolder`, `ogg`.
  - `config`: `xml`, `ini`, `gpl`, `lua`, `json`.
- **Excluded folder paths (`excludedFolderPaths`)**: Stored as path prefixes matched via `startsWith` against the file's absolute path in the reference implementation. *(Cross-platform clients should treat these with care when syncing `exclusion_filter.json` across OSes.)*
- **Trash**: Excluded by default (`syncTrash = false`, covering both `.Trash/` and `.trash/`).
- **Modes**: Supports blacklist mode (`isWhitelistMode = false`, default) and whitelist mode (`isWhitelistMode = true`).
  - `includedExtensions` acts as an optional outer extension allowlist override (replacing the scope defaults above when non-null).
  - > **Note (known legacy whitelist quirk):** In the existing reference implementation, `isWhitelistMode = true` evaluates `excludedExtensions`, `excludedFolderPaths`, and `regexPatterns` as the whitelist match criteria (allowing everything non-transient when all three are empty). Keep `includedExtensions` as the outer extension gate until both clients harmonize on a major revision.

---

## 5. Sync Metadata & Tombstones
Each tracked item is uniquely keyed by `(serviceId, scope, relativePath)` and stores:
- `localSha256` (nullable when locally deleted)
- `remoteHash` (provider ETag, MD5, or SHA-256; nullable when remotely deleted or unavailable)
- `localLastModified`, `remoteLastModified` (Unix epoch ms)
- `sizeBytes`
- `lastSyncedAt` (Unix epoch ms)
- `deviceId`
- `isDeletedLocally` (boolean)
- `isDeletedRemotely` (boolean)
- `tombstoneEpochMs` (Unix epoch ms)
- `syncStatus` (`IN_SYNC`, `CONFLICT`, `PENDING_UPLOAD`, `PENDING_DOWNLOAD`)

### 5.1 Optimization & Drift Invariants
- **Local stat-cache**: If `sizeBytes` and `localLastModified` match the persisted base record, clients **MAY** reuse `localSha256` without re-reading file bytes (the reference implementation bypasses the stat-cache for config files so semantic diffs always hash fresh bytes).
- **Remote header inspection**: Remote files **MUST NOT** be downloaded solely to inspect hashes; use listing metadata (ETag, checksum, size, mtime).
- **Change detection precedence & timestamp drift tolerance**:
  - **Local (`isLocalModified`)**: If both `local.sha256` and `base.localSha256` are non-null, compare directly. Otherwise mark modified if `sizeBytes` differs or `|local.lastModified - base.localLastModified| > 2000 ms`.
  - **Remote (`isRemoteModified`)**:
    1. If both `base.remoteHash` and `remote.contentHash` are non-blank, trim whitespace/quotes; if lengths match, compare case-insensitively.
    2. Else if both `base.remoteLastModified > 0` and `remote.lastModifiedEpochMs > 0`, mark modified if `|timeDiff| > 2000 ms` OR `remote.sizeBytes != base.sizeBytes`.
    3. Else for legacy records where `base.remoteLastModified == 0` and `base.lastSyncedAt > 0`, mark modified if `remote.sizeBytes != base.sizeBytes` OR `remote.lastModifiedEpochMs > base.lastSyncedAt + 2000 ms`.
    4. Else mark modified if `remote.sizeBytes != base.sizeBytes`.
- **Tombstone GC**: Purge a tombstone once deletion has been propagated and neither side contains the file (`DUAL_DELETION` / detached). Clients **MAY** also run periodic TTL purging after a retention window (default: `30 days`).
- **Rename/Move heuristic**: If a local tombstone and a newly added local file in the same pass share an identical `sha256`, clients **MAY** classify it as a move/rename and relocate remotely when supported. *(Optional optimization; not yet required for parity.)*

---

## 6. Three-Way Reconciliation State Matrix
Golden vectors: [`fixtures/reconciliation_cases.json`](fixtures/reconciliation_cases.json).

| ID | Local vs Base ($S_L$ vs $S_B$) | Remote vs Base ($S_R$ vs $S_B$) | Classification | Action |
| :---: | :--- | :--- | :--- | :--- |
| **01** | Unchanged | Unchanged | `IN_SYNC` | Skip (0 bytes) |
| **02** | Modified | Unchanged | `CLEAN_LOCAL_MOD` | Upload; update $S_B$ |
| **03** | Unchanged | Modified | `CLEAN_REMOTE_MOD` | Download; update $S_B$ |
| **04** | Deleted ($S_L = \emptyset$) | Unchanged | `LOCAL_DELETION` | Apply `remoteDeletionPolicy` |
| **05** | Unchanged | Deleted ($S_R = \emptyset$) | `REMOTE_DELETION` | Apply `localDeletionPolicy` *(Config exception: re-upload as `CLEAN_LOCAL_MOD`)* |
| **06** | New ($S_B = \emptyset$) | Absent | `NEW_LOCAL_FILE` | Upload; insert $S_B$ |
| **07** | Absent | New ($S_B = \emptyset$) | `NEW_REMOTE_FILE` | Download; insert $S_B$ |
| **08** | Modified | Modified | `TRUE_CONFLICT` | If content is identical (matching equal-length quote-trimmed case-insensitive hashes, or `local.sizeBytes == remote.sizeBytes > 0` with timestamps within `±2000 ms`) or semantic config diff = 0 → converge & update $S_B$. Else hold for conflict resolution |
| **09** | Deleted (tombstone) | Modified | `DELETE_MOD_CONFLICT` | Hold for user conflict resolution |
| **10** | Modified | Deleted (tombstone) | `MOD_DELETE_CONFLICT` | Hold for user conflict resolution *(Config exception: re-upload as `CLEAN_LOCAL_MOD`)* |
| **11** | Deleted | Deleted | `DUAL_DELETION` | Purge tombstone |
| **12** | New ($S_B = \emptyset$) | New ($S_B = \emptyset$) | `INITIAL_COLLISION` | If content is identical (matching equal-length quote-trimmed case-insensitive hashes, or `local.sizeBytes == remote.sizeBytes > 0` with timestamps within `±2000 ms`) → link & insert $S_B$. Else hold for conflict resolution |

> **Note (size+timestamp heuristic caveat):** Falling back to `local.sizeBytes == remote.sizeBytes > 0` within `±2000 ms` when hashes are unavailable or have different lengths (e.g., MD5 vs SHA-256) can falsely converge two distinct edits of identical byte length made within 2 seconds.

### 6.1 Active Tombstone Rules
- When `base.isDeletedLocally == true`:
  - Both absent → `DUAL_DELETION`.
  - Remote present & modified vs base → `DELETE_MOD_CONFLICT`.
  - Remote present & unchanged vs base → `LOCAL_DELETION`.
  - *(Edge case: if a local file has reappeared at the same path while `isDeletedLocally == true`, target behavior is to treat the recreated local file as active rather than silently deleting the remote copy. Note that the current reference implementation does not check `hasLocal` in this branch.)*
- When `base.isDeletedRemotely == true`:
  - Both absent → `DUAL_DELETION`.
  - Local present & modified vs base → `MOD_DELETE_CONFLICT`.
  - Local present & unchanged vs base → `REMOTE_DELETION`.
  - *(Edge case: same caveat applies if a remote file reappears while `isDeletedRemotely == true`.)*

### 6.2 Conflict Resolution Actions
- `ChoosePrimary(version)`: Chosen version overwrites canonical path on participating endpoints.
- `KeepAlongside` / `KeepBoth`: Preserves conflicting versions using `"<BaseName> (<OriginSuffix>).<Extension>"` (omit `.` when there is no extension). In the reference implementation, remote versions are downloaded alongside while the local copy remains at the canonical path; clients **SHOULD** sanitize filesystem-illegal characters (`[/\\:*?"<>|]`) in `<OriginSuffix>`, where `<OriginSuffix>` is:
  - Local version: `"Local"`.
  - Remote version (standard scope): `"<serviceName>"`.
  - Remote version (custom folder mapping): `"<serviceName> - <mappingRemotePath>"` (leading/trailing `/` trimmed, internal `/` replaced with `_`).
- `ResolveSelection(primary, alongside[])`: Designates one primary and branches the remaining selected versions alongside.
- `Skip`: Leaves the conflict unresolved and makes no file changes.

---

## 7. Deletion Policies & Mass-Deletion Circuit Breaker
- **`remoteDeletionPolicy`** (default: `MOVE_TO_REMOTE_TRASH`): `MOVE_TO_REMOTE_TRASH`, `DELETE_PERMANENTLY`, `DETACH_AND_KEEP_REMOTE`, `ASK_USER`.
- **`localDeletionPolicy`** (default: `MOVE_TO_LOCAL_TRASH`): `MOVE_TO_LOCAL_TRASH`, `DELETE_LOCAL_PERMANENTLY`, `KEEP_LOCAL_AND_DETACH`, `ASK_USER`.
- **Mass-deletion circuit breaker**: Evaluate:
  - `deletionPercentage = (candidateDeletionCount / totalRepositoryCount) * 100` (or `100` when `totalRepositoryCount == 0`).
  - `countExceeded = candidateDeletionCount > maxDeletionCount` (default: `5`).
  - `percentageExceeded = deletionPercentage > maxDeletionPercentage` (default: `25`).
  - **Trip condition**: `countExceeded AND (totalRepositoryCount < 10 OR percentageExceeded)`.
  - When tripped, the client **MUST** halt the pass without deleting any local or remote files and require explicit user confirmation.

---

## 8. Scope Isolation & Custom Folder Mappings
- Each custom folder mapping has scope `"custom_<mappingId>"` (schema: [`schemas/sync_mappings.schema.json`](schemas/sync_mappings.schema.json)).
- `remoteFolderPath` is resolved relative to the **provider root** (not `<RemoteRoot>`). Current clients store `localFolderPath` as an absolute OS path, which is not portable across devices/OSes if `sync_mappings.json` is restored elsewhere.
- Because `scope` is part of the `sync_metadata` primary key, a mapped folder inside `<NotesRoot>` can sync with a collaborative remote independently while also participating in the `"notes"` backup scope without corrupting either base state.
- **Per-item transactional commits**: Clients **SHOULD** persist updated `sync_metadata` immediately after each successful file transfer so interrupted passes preserve valid progress.
- **Mutual exclusion**: Clients **MUST** prevent concurrent sync passes against the same workspace/service using advisory locking.
