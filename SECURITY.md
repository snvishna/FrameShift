# Security Policy

## Security & Privacy Architecture

FrameShift is engineered around least-privilege access and strict trust boundaries:

- **Zero Broad Storage Access:** Local folders and photos are accessed strictly through Android's user-consented Storage Access Framework (`OpenDocumentTree`), Photo Picker (`PickMultipleVisualMedia`) and the share sheet, where the sharing app grants access to exactly the photos shared.
- **Hardened share target:** `ShareActivity` and the launcher are the only exported activities. Shares are accepted only as `image/*` `content://` URIs; `file://` URIs are refused so another app cannot make FrameShift read its private files. Shared bytes are staged in `noBackupFilesDir/share_staging/` and batch names are confined to that folder.
- **No accounts or sign-in:** FrameShift never asks for a Google (or any other) account and holds no tokens. Photos arrive only through Android's own pickers, and the app makes no network requests of its own (Google's ML Kit sends usage diagnostics, see [PRIVACY.md](PRIVACY.md)).
- **Canonical Path Confinement:** All stored album files are validated via `File.canonicalPath` boundaries strictly inside `context.filesDir/albums/` before write or delete operations.
- **Data stays on the device:** Auto Backup and device-to-device transfer are disabled. Photos, albums and settings live only in app-private storage, which Android encrypts at rest; a reinstall restores them only if the user chose *Keep app data* when uninstalling.
- **Parameterized Persistence:** All Room database operations use parameterized bindings.

## Reporting a Vulnerability

If you discover a security vulnerability, please **do not** open a public issue. Instead, report it privately via GitHub Security Advisories (**Repository → Security → Advisories → Report a vulnerability**) with steps to reproduce and impact details. We aim to acknowledge reports within 48 hours.
