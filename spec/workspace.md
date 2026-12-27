# Workspace Specification

**Spec Version:** 1.0.0

Defines the user's logical notes workspace, special folder roles, color inheritance, trash lifecycle, and file-name template syntax.

---

## 1. Workspace Root & Supported Files
A workspace root (`<NotesRoot>/`) contains user folders and document files.
- **Primary supported document extensions** (case-insensitive): `xopp`, `xoj`, `pdf`.
- **Associated audio extension**: `ogg` (referenced from `.xopp` documents).
- **Hidden/control entries**: Entries starting with `.` (such as `.aoppfolder`, `.Trash`, `.autosave.xopp`) as well as backup filenames ending in `~` or containing `.autosave.` (case-insensitive) are metadata or transient entries and **MUST NOT** be displayed as ordinary user documents.

---

## 2. Special Folder Roles
Clients recognize three built-in folder roles (derived from `.aoppfolder`'s `role` field, or inferred from case-insensitive folder name when `.aoppfolder` is absent):

| Folder Name (default) | `role` | Default Color | Default Icon | Default Pinned |
| :--- | :--- | :--- | :--- | :---: |
| `Emergency Saves` | `emergency` | `#E06C75` | `emergency` | `true` |
| `Imported` | `import` *(alias: `imported`)* | *(none)* | `import` | `true` |
| `Audio` | `audio` | *(none)* | `audio` | `false` |

An explicit value in `.aoppfolder` **MUST** override the built-in default (except a blank `role` falls back to the detected role).

---

## 3. Folder Color Inheritance
To determine the effective display color of a folder inside `<NotesRoot>`:
1. If the folder's own `.aoppfolder` specifies a non-blank `color`, use it. (If `.aoppfolder` is present with an explicit blank or `null` `color`, treat it as uncolored and fall through to step 2 rather than falling back to a role default.)
2. Otherwise, if the folder has no `.aoppfolder` color override and has a role default color (e.g., `Emergency Saves` → `#E06C75`), use that default color; otherwise walk upward through ancestor folders strictly inside `<NotesRoot>`, returning the first non-blank effective color (explicit or role-default) found.
3. Stop immediately upon reaching `<NotesRoot>`, exiting `<NotesRoot>` (canonical path check), encountering a previously visited canonical directory (symlink cycle guard), or exceeding a maximum traversal depth of `32`.
4. The root directory itself never inherits a color.

---

## 4. Local Trash Lifecycle
- Trashed items live inside `<NotesRoot>/.Trash/` with metadata tracked in `<NotesRoot>/.Trash/.trash_manifest.json` (see [`file-formats.md`](file-formats.md)).
- **Unique entry naming**: To avoid overwriting identically named files moved in the same batch or millisecond, allocate trash entry names as:
  - First attempt: `<epochMs>_<originalBasename>`
  - On collision: `<epochMs>_<counter>_<originalBasename>` starting at `counter = 1` until unused.
- **Data-preserving move**: Moving files into or out of trash **SHOULD** attempt an atomic rename first and **MUST NOT** silently overwrite an existing destination. When falling back to cross-filesystem copy, the client **MUST** verify the destination exists with the exact source byte length before deleting the source file, and **SHOULD** preserve the original `lastModified` timestamp. Folder trash/restore uses atomic rename (no byte-copy fallback).
- **Associated files & restore mtime**: When trashing a note, clients **SHOULD** move associated autosave/backup files into `.Trash/` with their own manifest entries (used to avoid misclassifying notes with trashed autosaves as empty). On restore, restore `lastModified` from the manifest entry if `> 0`, falling back to the trash entry's `lastModified`. Emptying trash removes all entries inside `.Trash/`, including `.trash_manifest.json`.
- **Safe restore**: Any `path` read from `.trash_manifest.json` **MUST** resolve canonically inside `<NotesRoot>` before restoring. Tampered or escaping paths **MUST** be rejected.
- **Display name**: Prefer the basename of the manifest's `path` field (preserves the original name even when collision counters were added); otherwise strip a leading `^\d{10,}_` timestamp prefix.
- **Atomic manifest updates**: Write `.trash_manifest.json` to a sibling temp file first, then atomically replace the manifest (falling back to copy-overwrite and deleting the temp file if atomic rename fails).

---

## 5. File-Name Template Syntax
Templates dynamically generate filenames for new notes, copies, exports, and shares.

### 5.1 Default Templates
| Purpose | Default Template |
| :--- | :--- |
| New note | `{datetime:yyyy-MM-dd-'Note'-HH-mm}` |
| Save as / copy | `{name}_copy` |
| Export PDF | `{name}` |
| Share PDF | `{name}` |
| Share `.xopp` | `{name}` |

### 5.2 Supported Placeholders
| Category | Placeholder | Meaning |
| :--- | :--- | :--- |
| Date & Time | `{date}` | Current date (`yyyy-MM-dd`) |
| | `{time}` | Current time (`HH-mm`) |
| | `{datetime}` | Current date and time (`yyyy-MM-dd_HH-mm`) |
| | `{year}`, `{month}`, `{day}`, `{hour}`, `{minute}`, `{second}` | Zero-padded components (`yyyy`, `MM`, `dd`, `HH`, `mm`, `ss`) |
| | `{datetime:PATTERN}` | Custom date/time format pattern using **Java `SimpleDateFormat` syntax** (e.g., single-quoted literals like `'Note'`, evaluated in the user's locale); invalid patterns fall back to `yyyy-MM-dd_HH-mm` |
| Folders | `{folder}`, `{folder:0}` | Immediate parent folder name (defaults to `"Notes"` when unavailable) |
| | `{folder:N}` | Ancestor folder name `N` levels above parent (falls back to immediate parent folder when `N` exceeds depth within `<NotesRoot>`) |
| | `{folders}` | Relative folder path from `<NotesRoot>`, joined with `_` (falls back to immediate parent folder name at `<NotesRoot>` or when root is unknown) |
| File Info | `{filename}` | Original file name with extension (defaults to `"<fallback>.xopp"`) |
| | `{name}` | Original file name without extension (defaults to `<fallback>`) |
| | `{ext}` | File extension without leading dot (defaults to `"xopp"`) |
| Timestamps | `{created}`, `{created:PATTERN}` | Document creation date (defaults to file mtime, then current time; default format `yyyy-MM-dd`; invalid `PATTERN` falls back to `yyyy-MM-dd`) |
| | `{modified}`, `{modified:PATTERN}` | Document last modified date (defaults to file mtime, then current time; default format `yyyy-MM-dd`; invalid `PATTERN` falls back to `yyyy-MM-dd`) |
| Random | `{random}` | 4 random ASCII alphanumeric characters (`[0-9a-zA-Z]`) |
| | `{random:N}` | `N` random ASCII alphanumeric characters (`N` clamped to `[1, 32]`) |

### 5.3 Sanitization
- Characters matching `[/\\:*?"<>|]` **MUST** be replaced with `_`.
- Control whitespace (`\r`, `\n`, `\t`) **MUST** be replaced with a single space (` `).
- Leading/trailing whitespace and leading/trailing dots (`.`) are trimmed (clients **SHOULD** trim whitespace again after stripping dots so inputs like `"foo ."` do not retain trailing spaces). Empty results fall back to `"Note"` (or caller-provided fallback).
