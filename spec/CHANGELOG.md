# Aournal++ Specification Changelog

All notable changes to the platform-agnostic Aournal++ interoperability specification are documented here.
This specification follows [Semantic Versioning](https://semver.org/):
- **MAJOR**: Breaking change to on-disk formats, remote layout, or reconciliation semantics.
- **MINOR**: Backward-compatible additions (new optional fields, new fixture vectors, new provider types).
- **PATCH**: Clarifications, typo fixes, or stricter documentation without behavioral change.

## 1.0.0 (2026-12-27)
- Initial platform-agnostic extraction covering:
  - Workspace layout, folder roles, trash lifecycle, and file-name templates (`workspace.md`).
  - On-disk formats: `.aoppfolder`, `.trash_manifest.json`, `.xopp` creator fingerprints, and `.ogg` Vorbis metadata (`file-formats.md`).
  - Three-way reconciliation state machine, tombstones, deletion policies, circuit breaker, multi-endpoint symmetry, account keys, and exclusion rules (`sync.md`).
  - Device-isolated configuration synchronization, `.config/` allowlist, semantic JSON diffing, and local-authoritative rule (`config-sync.md`).
  - Formal JSON Schemas (`schemas/`) and golden test fixtures (`fixtures/`).
- Documented existing legacy details for future harmonization:
  - Local trash directory uses `.Trash/` while remote quarantine on non-Drive providers currently uses `.trash/<yyyy-MM-dd_HHmmss>/` at provider root (Google Drive uses native `trashed: true`).
  - `device_info.json` includes legacy numeric `osVersion` alongside optional additive `platform` and `osVersionString` fields; `deviceName` is optional on read in `device_info.schema.json` for legacy migration compatibility.
  - Legacy `.trash_manifest.json` plain-string entries remain accepted on read.
  - Added `schemas/prefs_bundle.schema.json` documenting the shared `__meta_types` key-value format for `app_settings.json`, `x11_prefs.json`, `backup_prefs.json`, and `document_hub_prefs.json`.
  - Clarified `#RRGGBB` vs. Android alpha-first `#AARRGGBB` hex colors, Java `SimpleDateFormat` template dialect, semantic-diff download vs. 0-byte upload wording, tombstone file-reappear edge case, and expanded golden fixtures.
  - Legacy whitelist-mode extension matching caveat documented in `sync.md`.
  - Creator fingerprint prefix-stripping edge cases flagged pending upstream Xournal++ default behavior analysis.
