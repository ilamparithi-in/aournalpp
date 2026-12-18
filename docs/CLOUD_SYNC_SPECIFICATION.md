# Cloud Synchronization Architecture Specification (Aournal++)

**Document Status:** Approved Architecture Specification (Three-Way Reconciliation & Tombstone Contract)  
**Target Repository:** `xopp-android` (`dev.ilamparithi.aournalpp.backup`)  
**Associated Architecture Decisions:** [ADR 0013](file:///home/ilam_common/DevHome/GitHub/xopp-android/docs/ADRs/0013-modular-cloud-backup-and-restore-subsystem.md), [ADR 0018](file:///home/ilam_common/DevHome/GitHub/xopp-android/docs/ADRs/0018-testing-strategy-testability-architecture-and-code-guidelines.md), [ADR 0019](file:///home/ilam_common/DevHome/GitHub/xopp-android/docs/ADRs/0019-security-hardening-and-future-security-architecture.md)

---

## 1. Executive Summary & Architectural Mandate

Aournal++ provides an offline-first, non-destructive, bidirectional cloud synchronization subsystem engineered to synchronize Xournal++ vector notes (`.xopp`), attached assets, and application configuration across personal cloud storage servers and heterogeneous client devices (Android tablets, Linux/macOS/Windows desktop installations).

### 1.1 Core Architectural Principles
1. **Deterministic 3-Way Reconciliation**: Evaluates current local state ($S_L$), persistent base state ($S_B$), and current remote state ($S_R$) to distinguish clean local edits, clean remote updates, true concurrent conflicts, and intentional deletions.
2. **Tombstone-Based Deletion Tracking**: Local and remote deletions are tracked via explicit tombstone records in SQLite/Room (`sync_metadata`), eliminating the "zombie file" resurrection defect where deleted notes are mistakenly re-downloaded as new cloud files.
3. **Decentralized Multi-Endpoint Symmetry (No "Primary Cloud")**: Each configured cloud service is an independent synchronization partner maintaining its own pairwise base state against local storage. Local storage serves as the single local repository; there is no artificial "primary cloud" hierarchy that arbitrarily overrides other services.
4. **Configurable Destructive Safety Controls**: File deletion is destructive and must never occur silently without user consent. Deletion propagation (both local-to-remote and remote-to-local) provides independent policy controls, optional trash quarantine, and mass-deletion threshold circuit breakers.
5. **Zero Data Loss Guarantee**: Local modifications are never silently overwritten. True concurrent collisions either branch into non-colliding alongside files with origin tags or hold for interactive user resolution.
6. **Multi-Protocol Abstraction**: Decoupled transport layer supporting Google Drive REST API v3, Nextcloud, WebDAV (RFC 4918), SFTP (`sshj`), SMB3 (`smbj`), and FTP/FTPS (`commons-net`).
7. **Hermetic Security & Sandboxing (SEC-01 to SEC-05)**: Hardware-backed keystore credentials (`EncryptedSharedPreferences`), canonical path boundary enforcement (`resolveSafeChild`), and restricted FileProvider scoping.

---

## 2. Supported Storage Providers & Transport Protocols

Endpoints are managed via `CloudStorageProvider` and instantiated through `StorageProviderFactory`:

| Provider Type | Protocol / Library | Default Port | Scheme | Authentication & Discovery |
| :--- | :--- | :---: | :---: | :--- |
| **`GOOGLE_DRIVE`** | Google Drive REST API v3 | 443 | `https` | RFC 7636 OAuth 2.0 PKCE with Custom Tabs redirect (`dev.ilamparithi.aournalpp:/oauth2redirect`) and auto-refreshing bearer tokens. |
| **`NEXTCLOUD`** | WebDAV / Nextcloud Client API | 443 | `https` | Nextcloud Login Flow v2 QR Code parser (`nc://`, JSON, or URI parameters) and dedicated App Passwords. |
| **`WEBDAV`** | Standard WebDAV (RFC 4918) | 443 | `https` / `http` | HTTP Basic / Digest authentication over OkHttp with XML multistatus parsing (`PROPFIND`, `MKCOL`). |
| **`SFTP`** | SSH File Transfer (`sshj`) | 22 | `sftp` | Password or ed25519 / RSA private keys with passphrase; host key fingerprint verification. |
| **`SMB3`** | SMBv2 / SMBv3 (`smbj`) | 445 | `smb` | NTLM authentication against Windows Shares, Samba, and NAS endpoints. |
| **`FTP`** | FTP / FTPS (`commons-net`) | 21 | `ftp` | Plain FTP, Explicit TLS (`FTPES`), and Implicit TLS (`FTPS`). |

### 2.1 Endpoint Uniqueness Validation
Each `ServiceConfig` computes a deterministic account key to prevent redundant duplicate sync registrations:
```kotlin
fun getAccountKey(): String = when (providerType) {
    StorageProviderType.GOOGLE_DRIVE -> "gdrive::${accountIdentifier.ifBlank { username }.lowercase()}"
    StorageProviderType.NEXTCLOUD, StorageProviderType.WEBDAV -> "${providerType.id}::${serverUrl.trimEnd('/').lowercase()}::${username.lowercase()}"
    StorageProviderType.SFTP, StorageProviderType.FTP -> "${providerType.id}::$host:$port::${username.lowercase()}"
    StorageProviderType.SMB3 -> "smb3::$host:$port/$shareName::${username.lowercase()}"
}
```

---

## 3. Data Scopes & Storage Topology

Sync operations are partitioned into functional domains:

```
Remote Storage Root (<RemoteRoot>/)
├── Notes/                                # Notes Domain (Mirrors $HOME/Notes/)
│   ├── Biology/
│   │   ├── Lecture1.xopp
│   │   └── diagram.png
│   └── Emergency Saves/                  # In-situ recovery documents
├── .devices/                             # Per-Device isolated configuration domain
│   └── <stable_device_uuid>/
│       ├── device_info.json              # Device metadata & sync timestamp
│       └── .config/
│           └── xournalpp/
│               ├── settings.xml          # Sanitized desktop/Android preferences
│               ├── palettes.ini
│               └── x11_prefs.json
├── .trash/                               # Optional Remote Trash / Quarantine (if enabled)
│   └── 2026-11-08_180000/
│       └── DeletedNote.xopp
└── [Custom Mappings Target]/             # Granular mapped directories
    └── MathProjects/
```

### 3.1 Complete Backup Domain
* **Notes Domain (`BackupScope.NOTES`)**: Mirrors the local workspace root (`$HOME/Notes/`, including `Emergency Saves/`) to `<RemoteRoot>/Notes/` (or `<RemoteRoot>/` if root-level notes are chosen).
* **Configuration Domain (`BackupScope.CONFIG`)**:
  * Stored under `<RemoteRoot>/.devices/<deviceId>/.config/` with accompanying `device_info.json`.
  * **Device Isolation**: Guarantees desktop settings (e.g., Linux X11 paths) or other tablets do not overwrite device-specific screen calibration, safe insets, or styling.
  * **Structured Allowlist**: `.config/` is a strictly structured directory; arbitrary or misplaced files inside `.config/` are **not** accepted as sync items (neither scanned locally nor discovered remotely). Only known structured paths are synced:
    - `.config/app_settings.json`, `.config/x11_prefs.json`, `.config/sync_mappings.json`, `.config/palette.gpl`
    - `.config/xournalpp/` direct config files (`*.xml`, `*.ini`, `*.gpl`, `*.lua`), `palettes/*.gpl`, and `plugins/<name>/*.lua`
    - `.config/openbox/*.xml` and `.config/gtk-3.0/{settings.ini,bookmarks}`
  * **Legacy Migration**: On first sync, legacy root-level `.config/` directories are automatically detected and migrated into the `.devices/<deviceId>/` structure.
  * **Folder Metadata (`.aoppfolder`)**: `.aoppfolder` files are classified as configuration files (participating in semantic JSON diffing and config reconciliation rules), **while remaining in their respective folder paths** (e.g., `<RemoteRoot>/Notes/<Folder>/.aoppfolder` or `<CustomMapping>/.aoppfolder`) rather than being placed under `.config/`.
  * **Local-Authoritative Config Rule (Remote Deletion Guard)**: Because config files represent active local state (device preferences or folder metadata), deleting the local copy when the remote copy disappears is unintuitive and destructive. Accordingly, for any file classified as a config file:
    - **State 10 (`MOD_DELETE_CONFLICT` — modified locally, missing remotely)**: Automatically reclassified as `CLEAN_LOCAL_MOD` (re-upload local config to remote and update $S_B$) without raising an interactive conflict prompt.
    - **State 05 (`REMOTE_DELETION` — unchanged locally, missing remotely)**: Automatically reclassified as `CLEAN_LOCAL_MOD` (re-upload local config to remote) rather than applying `LocalDeletionPolicy`.
    - **State 08 (`TRUE_CONFLICT`) & State 12 (`INITIAL_COLLISION`)**: When a remote copy *exists* and differs semantically, semantic diff suppression and interactive conflict resolution continue to apply as normal.

### 3.2 Custom Folder Mappings
* Maps arbitrary local directories (e.g. `~/Notes/Research` or external SAF folders) to specific remote paths (e.g. `/Nextcloud/Shared/Research`).
* Scope identifier is assigned as `"custom_<mappingId>"`.
* **Mapping Profiles (`MappingSet`)**: Reusable templates allowing rapid multi-folder mapping assignments across services.
* **Scope Isolation for Collaborative Remotes**:
  - A custom mapping frequently targets a **shared remote directory** (e.g. Nextcloud Group Folder, collaborative Google Drive share, team SMB share) where external collaborators push updates independently.
  - Because `scope` is part of the primary key in `sync_metadata` (`serviceId`, `scope`, `relativePath`), the mapping maintains its own **independent $S_{\text{base}}$ state**.
  - **Coexistence with Complete Backup**: If a mapped folder resides inside `$HOME/Notes/` (e.g. `$HOME/Notes/Bio` mapped to `/Shared/Bio/`):
    1. When a collaborator edits a note on `/Shared/Bio/`, the mapping scope cleanly pulls it into the local directory ($S_L$).
    2. During the next Complete Backup cycle, the complete backup scope (`notes`) recognizes that local storage was updated ($S_L \neq S_B(\text{notes})$), and cleanly backs it up to the user's personal complete backup archive on their own cloud.
    3. Neither domain interferes with or clobbers the other's synchronization state.

### 3.3 Exclusion & Sanitization Pipeline (`ExclusionFilterConfig`)
The scanner (`BackupScanner`) applies strict filtering before queuing candidate files:
* **Default Transient Files**: Automatically excludes `.autosave.xopp`, `.xopp~`, `.X0-lock`, `.X11-unix`, and `bootstrap_installed.ver`.
* **Transient Extensions**: Excludes `.sock`, `.swp`, `.tmp`, `.cache`, and `.log`.
* **Trash Management**: `.trash/` and discarded notes are skipped by default unless `syncTrash = true`.
* **Custom Rules**: Supports user-defined regex patterns, extension whitelists/blacklists, and path prefixes.

---

## 4. Differential Sync & Tombstone Database Subsystem

### 4.1 Schema Definition (`sync_metadata`)
The differential engine relies on Room database `SyncDatabase`. The entity tracks both active files and tombstone state:

```sql
CREATE TABLE sync_metadata (
    serviceId TEXT NOT NULL,
    relativePath TEXT NOT NULL,
    scope TEXT NOT NULL,
    localSha256 TEXT,                -- NULL if file is deleted locally (tombstone)
    remoteHash TEXT,                 -- ETag, MD5, or SHA-256 (NULL if deleted remotely)
    localLastModified INTEGER NOT NULL,
    remoteLastModified INTEGER NOT NULL DEFAULT 0,
    sizeBytes INTEGER NOT NULL,
    lastSyncedAt INTEGER NOT NULL,
    deviceId TEXT NOT NULL,
    isDeletedLocally INTEGER NOT NULL DEFAULT 0,  -- 1 if deleted locally (tombstone active)
    isDeletedRemotely INTEGER NOT NULL DEFAULT 0, -- 1 if deleted remotely (tombstone active)
    tombstoneEpochMs INTEGER NOT NULL DEFAULT 0,  -- Timestamp when deletion was recorded
    syncStatus TEXT NOT NULL DEFAULT 'IN_SYNC',   -- IN_SYNC, CONFLICT, PENDING_UPLOAD, PENDING_DOWNLOAD
    PRIMARY KEY (serviceId, scope, relativePath)
);

CREATE INDEX idx_sync_metadata_service_scope ON sync_metadata(serviceId, scope);
CREATE INDEX idx_sync_metadata_tombstone ON sync_metadata(serviceId, isDeletedLocally, isDeletedRemotely);
```

### 4.2 Tombstone Lifecycle & Garbage Collection
1. **Local Deletion Event**: When a local file is deleted by the user or file watcher:
   - The database record is NOT deleted immediately.
   - The entry is updated: `isDeletedLocally = 1, tombstoneEpochMs = System.currentTimeMillis(), localSha256 = null`.
   - On the next sync cycle, the engine recognizes that the file was intentionally deleted locally rather than assuming it is missing.
2. **Remote Deletion Event**: When the remote provider listing indicates a previously synced file is absent:
   - If local file is untouched, the entry is updated: `isDeletedRemotely = 1, tombstoneEpochMs = System.currentTimeMillis()`.
3. **Tombstone Pruning (GC)**:
   - A tombstone record is purged from `sync_metadata` when:
     - The deletion has been successfully propagated to the target endpoint, AND
     - Both local and remote storage no longer contain the file, OR
     - The tombstone age exceeds the retention window (default: 30 days).

### 4.3 Stat-Cache Performance & Drift Evaluation Invariants
To maintain negligible CPU, battery, and network overhead while executing 3-way reconciliation:
1. **Local Stat-Cache Optimization ($O(1)$ Ingress Filter)**:
   - During local filesystem traversal (`BackupScanner`), candidate files are evaluated via `(file.length() == record.sizeBytes && file.lastModified() == record.localLastModified)`.
   - If both match, the existing `record.localSha256` is reused directly from memory. The file is **never opened or read from flash storage**.
   - Full SHA-256 calculation executes **only** for files whose filesystem modification timestamp or length has changed.
2. **Remote Header & ETag Inspection**:
   - The remote state $S_R\text{.hash}$ is extracted directly from server-provided metadata:
     - Nextcloud / WebDAV: HTTP `<d:getetag>` multistatus attribute.
     - Google Drive: REST API v3 `md5Checksum` resource property.
     - SFTP / SMB / FTP: Directory listing `mtime` and `sizeBytes`.
   - Remote files are **never downloaded** solely to inspect their content hashes.
3. **Cross-Filesystem Timestamp Drift Window ($\pm 2000\text{ms}$)**:
   - Many storage backends and protocols quantize timestamps: FAT32 (2-second granularity), WebDAV/HTTP `Last-Modified` (1-second granularity), SMB (quantized timestamps).
   - When evaluating timestamp differences without definitive content hashes, a drift threshold of $\pm 2000\text{ms}$ (`2000L`) is applied to prevent false modification invalidations.
4. **Semantic Configuration Diffing (`ConfigDiffSyncEngine`)**:
   - For configuration files (`.json`, `.xml`, `.ini`, `.gpl`) and text-based formats (`.md`, `.txt`), superficial formatting changes (such as JSON key order, trailing whitespace, or platform newline differences) must never trigger false conflicts.
   - **Two-Stage Conflict Verification**:
     - *Stage 1 (Metadata Evaluation)*: If both local and remote states differ from base ($S_L \neq S_B$ and $S_R \neq S_B$), the file is initially flagged as a candidate conflict.
     - *Stage 2 (In-Flight Semantic Diff)*: Before surfacing a conflict to the user, the sync engine downloads the remote file to a transient cache and evaluates semantic changes via `ConfigDiffSyncEngine.hasContentChanges(localFile, tempRemoteFile)`.
     - For `.json`: Structural recursive semantic equality is verified, ignoring key ordering, whitespace, and indentation.
     - For `.xml`, `.ini`, and text: Whitespace-trimmed line diffing is applied.
     - *Convergence*: If the semantic diff yields 0 changes, the conflict is **suppressed**, transfer is skipped, and $S_B$ is aligned directly with `syncStatus = "IN_SYNC"`. Only files with genuine semantic differences are surfaced as `TRUE_CONFLICT`.
5. **Rename & Move Heuristic Detection**:
   - When a local file is deleted and a new file appears in the same sync pass:
   - If `newFile.sha256 == tombstoneRecord.localSha256`:
     - The event is classified as a **Rename/Move** rather than a destructive delete + upload.
     - On providers supporting remote renaming (WebDAV `MOVE`, Google Drive metadata update, SFTP/SMB rename), the remote file is relocated directly, avoiding redundant byte re-transfers.

---

## 5. Three-Way Reconciliation Contract

True bidirectional synchronization requires evaluating each file path against a definitive three-way state comparison:
* **$S_L$ (Local State)**: Current local file on disk (hash, mtime, existence).
* **$S_B$ (Base State)**: Last synchronized state stored in `sync_metadata` for this specific `serviceId`.
* **$S_R$ (Remote State)**: Current remote file on the cloud provider (hash/ETag, mtime, existence).

```mermaid
flowchart TD
    Base["Base State (S_B)<br/>[sync_metadata Room Table]"]
    Base -->|"Has Local Changed?"| Local["Local State (S_L)<br/>[Scanned Filesystem]"]
    Base -->|"Has Remote Changed?"| Remote["Remote State (S_R)<br/>[Cloud Provider Listing]"]
    Local -.->|"Compare S_L vs S_R"| Matrix{"3-Way Reconciler"}
    Remote -.-> Matrix
```

### 5.1 Reconciliation State Matrix

| State ID | Local vs Base ($S_L \text{ vs } S_B$) | Remote vs Base ($S_R \text{ vs } S_B$) | Reconciled Classification | Executed Action |
| :---: | :---: | :---: | :--- | :--- |
| **01** | **Unchanged** ($S_L = S_B$) | **Unchanged** ($S_R = S_B$) | `IN_SYNC` | **Skip**: 0 bytes transferred. |
| **02** | **Modified** ($S_L \neq S_B$) | **Unchanged** ($S_R = S_B$) | `CLEAN_LOCAL_MOD` | **Upload**: Push local changes to cloud. Update $S_B$. |
| **03** | **Unchanged** ($S_L = S_B$) | **Modified** ($S_R \neq S_B$) | `CLEAN_REMOTE_MOD` | **Download (Clean Ingress)**: Auto-pull remote changes to local. Update $S_B$. |
| **04** | **Deleted** ($S_L = \emptyset, S_B \neq \emptyset$) | **Unchanged** ($S_R = S_B$) | `LOCAL_DELETION` | **Evaluate Remote Deletion Policy**: Delete on cloud or quarantine to `.trash/`. Update/purge $S_B$. |
| **05** | **Unchanged** ($S_L = S_B$) | **Deleted** ($S_R = \emptyset, S_B \neq \emptyset$) | `REMOTE_DELETION` | **Evaluate Local Deletion Policy**: Delete local file or quarantine to local `.trash/`. Update/purge $S_B$. *(Exception: config files—including `.aoppfolder`—re-upload via `CLEAN_LOCAL_MOD` per Section 3.1.)* |
| **06** | **New File** ($S_L \neq \emptyset, S_B = \emptyset$) | **Does Not Exist** ($S_R = \emptyset$) | `NEW_LOCAL_FILE` | **Upload**: Create new file on cloud. Insert $S_B$. |
| **07** | **Does Not Exist** ($S_L = \emptyset$) | **New File** ($S_R \neq \emptyset, S_B = \emptyset$) | `NEW_REMOTE_FILE` | **Download (New Ingress)**: Auto-pull new cloud file. Insert $S_B$. |
| **08** | **Modified** ($S_L \neq S_B$) | **Modified** ($S_R \neq S_B$) | `TRUE_CONFLICT` | **Evaluate Hash / Semantic Diff**: If $S_L = S_R$ (identical hash) or semantic diff yields 0 changes (for config/text files), update $S_B$ (convergent edit, 0 bytes transferred). Else trigger **Interactive Conflict Resolution Prompt** (hold file, notify user, and display resolution dialog/screen). |
| **09** | **Deleted** ($S_L = \emptyset$) | **Modified** ($S_R \neq S_B$) | `DELETE_MOD_CONFLICT` | **Conflict**: Remote edited while deleted locally. Hold for user or resurrect remote edit alongside. |
| **10** | **Modified** ($S_L \neq S_B$) | **Deleted** ($S_R = \emptyset$) | `MOD_DELETE_CONFLICT` | **Conflict**: Local edited while deleted remotely. Hold for user or preserve local file as primary. *(Exception: config files—including `.aoppfolder`—auto-reupload via `CLEAN_LOCAL_MOD` per Section 3.1.)* |
| **11** | **Deleted** ($S_L = \emptyset$) | **Deleted** ($S_R = \emptyset$) | `DUAL_DELETION` | **Purge Tombstone**: Clean up $S_B$ entity completely. |
| **12** | **New File** ($S_L \neq \emptyset, S_B = \emptyset$) | **New File** ($S_R \neq \emptyset, S_B = \emptyset$) | `INITIAL_COLLISION` | **First-Time Sync Collision**: If $S_L = S_R$ (identical hash), link and insert $S_B$ (aligned, 0 bytes). If $S_L \neq S_R$, trigger **Interactive Conflict Resolution Prompt** (pre-existing files differ at same path). |

### 5.2 Elimination of False Conflicts via Base Verification
In the previous baseline implementation, whenever an existing local file was modified on desktop, the sync engine flagged a conflict because it only compared $S_L$ directly against $S_R$.  
Under the 3-Way Reconciliation Contract:
$$\text{If } S_L\text{.hash} == S_B\text{.localSha256} \quad \text{AND} \quad S_R\text{.hash} \neq S_B\text{.remoteHash}$$
The engine definitively proves that **the local user has not edited the document** since the last sync. The file is classified as **`CLEAN_REMOTE_MOD`** (State 03) and is **automatically downloaded** without interrupting the user with a conflict alert.

---

## 6. Configurable Deletion Policies & Destructive Safeguards

Deletion is an inherently destructive, irreversible operation across cloud and local storage. Therefore, deletion behavior must be explicitly configurable by the user with separate controls for local and remote directions.

```mermaid
flowchart TD
    Event["Deletion Event Detected"] --> Branch{"Deletion Origin"}
    Branch -->|"File Missing on Disk (S_L = ∅)"| LocalDel["Local Deletion Detected"]
    Branch -->|"File Missing on Cloud (S_R = ∅)"| RemoteDel["Remote Deletion Detected"]

    LocalDel --> RemotePolicy{"Apply RemoteDeletionPolicy"}
    RemotePolicy --> R1["MOVE_TO_REMOTE_TRASH<br/>(Default: Safe Remote Quarantine)"]
    RemotePolicy --> R2["DELETE_PERMANENTLY<br/>(Unlink from Cloud)"]
    RemotePolicy --> R3["DETACH_AND_KEEP_REMOTE<br/>(Keep on Cloud, Drop Local Record)"]
    RemotePolicy --> R4["ASK_USER<br/>(Interactive Prompt)"]

    RemoteDel --> LocalPolicy{"Apply LocalDeletionPolicy"}
    LocalPolicy --> L1["MOVE_TO_LOCAL_TRASH<br/>(Default: ~/Notes/.trash/)"]
    LocalPolicy --> L2["DELETE_LOCAL_PERMANENTLY<br/>(Unlink Local File)"]
    LocalPolicy --> L3["KEEP_LOCAL_AND_DETACH<br/>(Preserve Local Note)"]
    LocalPolicy --> L4["ASK_USER<br/>(Interactive Prompt)"]
```

### 6.1 Remote Deletion Policy (`RemoteDeletionPolicy`)
Governs what occurs on the remote cloud storage when a file is deleted locally on the Android device:

| Option | Behavior | Best Used For |
| :--- | :--- | :--- |
| **`MOVE_TO_REMOTE_TRASH`** *(Default)* | If the provider supports trash (e.g. Nextcloud Trashbin, Google Drive Trash), moves the remote file to trash. For generic protocols (SFTP/SMB/WebDAV), moves the file to `<RemoteRoot>/.trash/<timestamp>/`. | Safe daily operation; non-destructive recovery. |
| **`DELETE_PERMANENTLY`** | Immediately calls `provider.deleteFile(remotePath)`. | Users with constrained cloud quotas who want exact mirroring. |
| **`DETACH_AND_KEEP_REMOTE`** | Purges the local database record and retains the remote file. The remote file will not be re-downloaded to this device (tombstone prevents resurrection). | Devices syncing subset notes or users wanting archive-only cloud retention. |
| **`ASK_USER`** | Flags the deletion as a pending action in the Cloud Transfer Queue and prompts confirmation before deleting remote data. | High-security or sensitive collaborative shared folders. |

### 6.2 Local Deletion Policy (`LocalDeletionPolicy`)
Governs what occurs on the local Android tablet when a file is deleted on the cloud server by another device:

| Option | Behavior | Best Used For |
| :--- | :--- | :--- |
| **`MOVE_TO_LOCAL_TRASH`** *(Default)* | Moves the local file to `$HOME/Notes/.trash/<timestamp>/` with a 30-day retention window. | Default protection against accidental desktop deletions. |
| **`DELETE_LOCAL_PERMANENTLY`** | Deletes the file from local storage (`file.delete()`). | Users seeking 1:1 identical storage usage between desktop and tablet. |
| **`KEEP_LOCAL_AND_DETACH`** | Retains the local file and clears the remote sync metadata record. | Users who never want files removed from their device regardless of remote actions. |
| **`ASK_USER`** | Prompts an in-app dialog or high-priority notification before deleting any local files. | Collaborative folders where other team members manage cloud files. |

### 6.3 Mass-Deletion Safeguards (Circuit Breaker)
To protect against catastrophic accidental data loss (e.g., if a user unmounts a cloud drive, renames a remote root folder, or an upstream server bug returns an empty directory listing):
* **Configurable Deletion Threshold**: If a single sync pass detects that more than **`maxDeletionCount`** files (default: 5) or more than **`maxDeletionPercentage`** (default: 25%) of the repository would be deleted:
  1. The sync pass is **automatically halted**.
  2. No deletions are applied to local or remote storage.
  3. A persistent warning notification is raised: *"Mass deletion paused: 18 files marked for deletion on Nextcloud. Tap to review or confirm."*
  4. The user must explicitly approve the mass deletion in `CloudScreen`.

---

## 7. Synchronization Workflow Architecture

### 7.1 Unified Bidirectional Sync Pipeline (`performSync`)

The synchronization pipeline merges push and pull into a single cohesive pass per service:

```mermaid
sequenceDiagram
    autonumber
    actor User as UI / Background Worker
    participant Eng as BackupEngine
    participant Lock as CrossProcessLock
    participant Scan as BackupScanner
    participant DB as SyncMetadataDao
    participant Remote as CloudStorageProvider
    participant Queue as FileTransferQueueManager

    User->>Eng: performSync(serviceConfig)
    Eng->>Lock: tryAcquire(syncLock + serviceLock)
    alt Lock Unavailable
        Eng-->>User: Abort: Sync already active
    end
    Eng->>Remote: testConnection()
    
    rect rgb(240, 245, 255)
        Note over Eng,DB: Phase 1: Local & Remote Discovery
        Eng->>Scan: scanLocalFiles() -> Local State S_L
        Eng->>Remote: listRemoteFilesRecursively() -> Remote State S_R
        Eng->>DB: getAllForService(serviceId) -> Base State S_B
    end

    rect rgb(255, 248, 240)
        Note over Eng: Phase 2: 3-Way Reconciliation
        Eng->>Eng: Reconcile (S_L vs S_B vs S_R)
        Eng->>Eng: Evaluate Mass-Deletion Threshold
    end

    rect rgb(240, 255, 240)
        Note over Eng,Queue: Phase 3: Transfer & Deletion Execution
        Eng->>Queue: Enqueue Clean Ingress (Downloads)
        Eng->>Queue: Enqueue Clean Egress (Uploads)
        Eng->>Remote: Execute Remote Deletions (per RemoteDeletionPolicy)
        Eng->>Eng: Execute Local Deletions (per LocalDeletionPolicy)
        Queue->>DB: Update SyncMetadataEntity (hashes & clear tombstones)
    end

    Eng->>Lock: release()
    Eng-->>User: SyncResult (uploaded, downloaded, deleted, conflicts)
```

### 7.2 Parallel Transfer Pipeline & Dynamic Concurrency Control

File ingress (downloads) and egress (uploads) execute through a concurrent worker pool driven by Kotlin coroutine channels to maximize transport throughput across varying network conditions.

#### 7.2.1 Channel-Based Worker Architecture
1. **Work Distribution Channel**: Reconciled clean transfer items (`cleanDownloads` and `cleanUploads`) are dispatched through a shared work channel to a pool of concurrent worker coroutines.
2. **Dynamic Worker Pool (`concurrencyWorkers`)**: A supervisory coroutine monitors `FileTransferQueueManager.concurrencyWorkers` (bounded within $[1, 4]$, defaulting to 2). Worker coroutines continuously consume tasks from the channel.
3. **Adaptive Scaling Semantics**:
   - **Scale-Up**: When concurrency is increased during an active sync cycle, the supervisor launches additional worker coroutines up to the updated target limit.
   - **Scale-Down**: When concurrency is decreased, active workers evaluate the target threshold upon completing their current transfer and terminate gracefully without aborting in-flight streams.
4. **Failure Containment**: Transport exceptions or I/O errors on individual items are isolated to that item's execution context. A single transfer failure marks the corresponding queue item as failed in `FileTransferQueueManager` and records the error, allowing sibling worker streams to continue processing remaining items.

#### 7.2.2 Transactional Metadata Commits
Each worker updates `SyncMetadataDao` immediately following a successful file transfer. Metadata writes are committed per-item to ensure that interrupted sync passes retain valid metadata for all completed transfers without requiring rollbacks of successfully synchronized files.

---

## 8. Multi-Source Synchronization (Decentralized Symmetry)

### 8.1 Why There Is No "Primary Cloud"
In earlier iterations, the system designated the first-registered cloud service as a "primary cloud" that had final authority over multi-cloud conflicts. In this updated architecture:

> [!IMPORTANT]
> **Architectural Mandate: The "Primary Cloud" concept is abolished.**  
> There is no necessity or architectural justification for a "primary cloud" in Aournal++.

1. **Local Storage as Authoritative Hub**: The local filesystem (`$HOME/Notes/`) is the single local repository and source of truth on the Android device.
2. **Independent Pairwise Synchronization**: Each configured cloud service (e.g., Nextcloud for personal notes, Google Drive for school/work, SMB3 for home NAS) maintains its own independent base state in `sync_metadata` keyed by `(serviceId, scope, relativePath)`.
3. **Decoupled Asynchronous Execution**:
   - When syncing with Nextcloud, the engine reconciles $S_L$ vs $S_B(\text{Nextcloud})$ vs $S_R(\text{Nextcloud})$.
   - When syncing with Google Drive, the engine reconciles $S_L$ vs $S_B(\text{GoogleDrive})$ vs $S_R(\text{GoogleDrive})$.
4. **Natural Cross-Service Propagation**:
   - If a new note is added or edited on Nextcloud, it is cleanly pulled into local storage ($S_L$).
   - On the subsequent sync with Google Drive, $S_L$ is newer than $S_B(\text{GoogleDrive})$, so the file is cleanly uploaded to Google Drive.
   - Local storage naturally federates changes across all endpoints without needing an artificial hierarchy.
5. **Multi-Remote Divergence Handling**:
   - If two cloud endpoints diverge while the tablet is offline (e.g., edited independently on desktop Nextcloud and school Google Drive):
   - The engine does NOT let the first cloud blindly overwrite the other.
   - It identifies that both remotes differ from the local base state and generates a **`FileConflictGroup`**, presenting the user with origin metadata (e.g., *"Nextcloud version"* vs *"Google Drive version"* vs *"Local version"*).

---

## 9. Conflict Detection & Classification Architecture

### 9.1 Conflict Triggers Under 3-Way Reconciliation
A `FileConflictGroup` is triggered strictly when true concurrent divergence occurs:
1. **Concurrent Modification ($S_L \neq S_B \land S_R \neq S_B \land S_L \neq S_R$)**: Both the local file and the remote file were modified since the last synchronization, and their content hashes differ.
2. **Edit-Delete Conflict ($S_L = \emptyset \land S_R \neq S_B$)**: The file was deleted locally but modified remotely, or vice versa.
3. **Multi-Service Divergence**: The same file was modified concurrently on two distinct cloud providers before the tablet could synchronize.

### 9.2 Fingerprint Extraction (`FingerprintParser`)
When a conflict involves a Xournal++ note (`.xopp`), the engine decompresses the GZIP header and parses the XML `creator` attribute:
* **Application Identification**: Differentiates between `Aournal++` and `Desktop Xournal++ <version>`.
* **Hardware Identification**: Extracts device tags (e.g. `(Device: Lenovo Tab P12)`, `(Device: Samsung Galaxy Tab S9)`). If absent, defaults to `"Desktop PC"`.
* **Result**: Conflicting versions display clear origin cards in the UI: *"Desktop PC (Nextcloud)"* vs *"Lenovo Tab P12 (Local)"*.

### 9.3 Interactive Conflict Resolution Prompt & Workflow

Whenever a true conflict occurs ($S_L \neq S_B \land S_R \neq S_B$):
1. **Immediate Execution Guard**: The conflicting transfer is immediately held. The local file is **never** silently overwritten, and the remote file is not corrupted.
2. **Interactive Prompt Triggering**:
   - **Foreground Execution**: The app immediately surfaces the interactive **`MultiServiceConflictDialog`** or routes to **`ConflictResolutionScreen`**.
   - **Background Worker (`BackupWorker`)**: The conflict is recorded in **`ConflictPersistenceManager`** (`unresolved_cloud_conflicts.json`), a badge indicator appears on the bottom navigation **Cloud** tab, and an `IMPORTANCE_DEFAULT` alert notification is posted.
3. **Card-Based Inspection**: The user is presented with visual origin cards parsed via `FingerprintParser` (e.g. *"Lenovo Tab P12 (Local)"* vs *"Desktop PC (Nextcloud)"* vs *"Work Laptop (Google Drive)"*), including exact file sizes, timestamps, and thumbnail previews.

```mermaid
flowchart TD
    Trigger["True Conflict Encountered<br/>(S_L ≠ S_B ∧ S_R ≠ S_B)"] --> Dialog["Interactive Conflict Resolution Screen / Dialog"]
    Dialog --> Opt1["ChoosePrimary<br/>(One winner overwrites the canonical destination)"]
    Dialog --> Opt2["KeepAlongside / KeepBoth<br/>(Non-destructive branching with origin suffixes)"]
    Dialog --> Opt3["ResolveSelection<br/>(Designate primary and branch remaining selected)"]
    Dialog --> Opt4["Diff Inspection<br/>(Side-by-side colorized diff viewer)"]
```

1. **`ChoosePrimary(chosenVersion)`**: The chosen version (e.g., Local or specific Remote) becomes the single authoritative canonical file; all other participating endpoints are updated to align with this choice.
2. **`KeepAlongside(versionsToKeep)` / `KeepBoth`**:
   - Non-destructive preservation by branching.
   - Retains the local file and downloads the remote versions using structured origin suffixes:
     $$\text{Filename} = \text{BaseName} + \text{ " ("} + \text{OriginSuffix} + \text{")"} + \text{Extension}$$
     *Example:* `Calculus_Notes (Desktop PC).xopp` and `Calculus_Notes (Google Drive).xopp`.
3. **`ResolveSelection(primaryVersion, alongsideVersions)`**: Designates one primary file while archiving others alongside in a single action.
4. **Interactive Diff Inspection (`ConfigDiffActivity`)**: For configuration files, XML, JSON, or Markdown notes, launches a side-by-side colorized diff viewer (`ADDED`, `DELETED`, `UNCHANGED`).

---

## 10. Automation, Scheduling & WorkManager Execution

### 10.1 Background Orchestration (`BackupScheduler` & `BackupWorker`)
Synchronization tasks are orchestrated via Android Jetpack `WorkManager`:
1. **Periodic Interval Sync**: Configurable background interval (15m, 30m, 1h, 24h) with exponential backoff (`30s`).
2. **Daily Scheduled Sync**: Fires once every 24 hours at a user-specified time (default: `02:00 AM`).
3. **On-App-Exit Sync**: Enqueued when the user closes or backgrounds the app (`triggerOnAppExitSync`).
4. **On-Launch Remote Check**: Evaluates remote modifications 2.5 seconds after app startup if online.
5. **In-App Periodic Timer**: `MainActivity` runs a coroutine timer when the app is actively in the foreground.

### 10.2 Android 14+ Foreground Service Integration
* Background tasks attach `FOREGROUND_SERVICE_TYPE_DATA_SYNC` notifications.
* Renders individual per-worker transfer progress, item counts, and live transfer speeds (KB/s, MB/s) collected from `FileTransferQueueManager`.
* Unresolved sync conflicts post a dedicated `IMPORTANCE_DEFAULT` alert directing the user to `CloudScreen`.

---

## 11. Verification & Testing Matrix

Per [ADR 0018](file:///home/ilam_common/DevHome/GitHub/xopp-android/docs/ADRs/0018-testing-strategy-testability-architecture-and-code-guidelines.md), all cloud sync components are verified through deterministic host unit tests without platform mocks:

| Test Suite | Scope & Verification Invariants |
| :--- | :--- |
| **`ThreeWayReconciliationTest.kt`** | Verifies all 12 state transitions in the 3-Way Reconciliation matrix (clean ingress, clean egress, tombstone generation, initial sync collisions, concurrent collisions). |
| **`TombstoneLifecycleTest.kt`** | Verifies that local deletions write tombstone records, prevent resurrection on sync, and purge only after confirmation. |
| **`DeletionPolicyTest.kt`** | Tests `MOVE_TO_TRASH`, `DELETE_PERMANENTLY`, and `DETACH` behaviors for both local and remote deletion policies. |
| **`MassDeletionCircuitBreakerTest.kt`** | Verifies that deletions exceeding `maxDeletionCount` or `maxDeletionPercentage` immediately halt sync and raise circuit breaker alerts. |
| **`MultiServiceSymmetryTest.kt`** | Verifies that multiple configured cloud services synchronize symmetrically without primary cloud bias. |
| **`SecurityBoundaryTest.kt`** | Confirms `resolveSafeChild` rejects canonical path traversal attempts escaping the sandbox root (`../`). |
