# ADR 0013: Modular Cloud Backup and Restore Subsystem (Nextcloud, WebDAV, Google Drive, SFTP, SMB3, FTP)

## Status
Accepted (Specification maintained in [`docs/CLOUD_SYNC_SPECIFICATION.md`](../CLOUD_SYNC_SPECIFICATION.md))

> [!IMPORTANT]
> **Single Source of Truth for Sync Specification**: All detailed protocol specifications, data scope topology, Room schema (`sync_metadata`), 3-way reconciliation state matrix ($S_L$ vs $S_B$ vs $S_R$), deletion policies, mass-deletion circuit breaker, semantic config diffing, multi-service symmetry, conflict resolution workflows, concurrency controls, and scheduling rules are maintained authoritatively in [**`docs/CLOUD_SYNC_SPECIFICATION.md`**](../CLOUD_SYNC_SPECIFICATION.md).
>
> This ADR records only the high-level architectural decision to adopt a modular, multi-protocol cloud backup subsystem inside Aournal++.

## Context
Users require offline-first, non-destructive cloud backup and bidirectional synchronization for Xournal++ notes (`.xopp`), assets, folder metadata (`.aoppfolder`), and device configuration across heterogeneous self-hosted and consumer cloud providers — without requiring external sync apps or locking users into a single vendor.

## Decision

1. **Modular Provider Abstraction (`CloudStorageProvider` & `StorageProviderFactory`)**:
   - Decouple transport protocols from note synchronization logic behind a common provider interface supporting Google Drive, Nextcloud, WebDAV, SFTP, SMB3, and FTP/FTPS.
   - See [CLOUD_SYNC_SPECIFICATION.md § 2](../CLOUD_SYNC_SPECIFICATION.md#2-supported-storage-providers--transport-protocols) for supported protocols, authentication mechanisms (OAuth2 PKCE, Nextcloud QR Login Flow, SSH keys), and endpoint uniqueness rules.

2. **Authoritative Sync Engine & Reconciliation Contract**:
   - Synchronization, differential hashing, tombstone tracking, deletion safeguards, semantic config diffing, and decentralized multi-service symmetry are governed by [CLOUD_SYNC_SPECIFICATION.md §§ 3–9](../CLOUD_SYNC_SPECIFICATION.md#3-data-scopes--storage-topology).
   - Detailed transport security controls (per-service TLS verification, `LanOnlyCleartextInterceptor`, SFTP TOFU host key verification) are documented in [ADR 0019](0019-security-hardening-and-future-security-architecture.md).

3. **Background Automation & Notifications**:
   - Background scheduling and WorkManager execution are specified in [CLOUD_SYNC_SPECIFICATION.md § 10](../CLOUD_SYNC_SPECIFICATION.md#10-automation-scheduling--workmanager-execution) (note: the legacy 5-minute interval was removed; valid intervals are `0, 15, 30, 60, 1440` minutes).
   - Per-service progress, completion, error, and action-required notifications are governed by [ADR 0020](0020-notifications-and-foreground-service-lifecycle.md).

4. **Material 3 Cloud Hub UI**:
   - Dedicated **Cloud** top-level tab (`CloudScreen`) integrating configured services, expandable mapping sets, live transfer queue, and sync statistics directly on screen (replacing the earlier standalone transfer queue subpage, `dec128a`), plus Quick Sync header controls and a dedicated **Cloud Backup & Sync** category in Settings (`SettingsNavigationHost`).
   - Interactive conflict resolution (`ConflictResolutionScreen`, `MultiServiceConflictDialog`, `ConfigDiffActivity`) and mass-deletion review (`MassDeletionReviewDialog`) surface only when user decisions are required.

5. **Secure Credential Storage**:
   - Server credentials, SSH fingerprints/keys, and OAuth tokens are persisted exclusively in `CredentialsVault` (see [ADR 0019](0019-security-hardening-and-future-security-architecture.md)).

## Consequences
- Users can synchronize notes across any major personal or self-hosted cloud protocol with zero-data-loss reconciliation guarantees.
- Spec evolution happens in a single document ([`docs/CLOUD_SYNC_SPECIFICATION.md`](../CLOUD_SYNC_SPECIFICATION.md)) rather than drifting across duplicate ADR text.
- Verification matrix and required unit tests are tracked in [CLOUD_SYNC_SPECIFICATION.md § 11](../CLOUD_SYNC_SPECIFICATION.md#11-verification--testing-matrix) under [ADR 0018](0018-testing-strategy-testability-architecture-and-code-guidelines.md).
