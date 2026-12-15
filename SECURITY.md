# Security Policy

## Security & Privacy Architecture

FrameShift is engineered around least-privilege access and strict trust boundaries:

- **Zero Broad Storage Access:** Local folders and photos are accessed strictly through Android's user-consented Storage Access Framework (`OpenDocumentTree`) and Photo Picker (`PickMultipleVisualMedia`).
- **No accounts or sign-in:** FrameShift never asks for a Google (or any other) account and holds no tokens. Photos arrive only through Android's own pickers, and the app makes no network requests of its own.
- **Canonical Path Confinement:** All cached album files are validated via `File.canonicalPath` boundaries strictly inside `context.filesDir/albums/` before write or delete operations.
- **Parameterized Persistence:** All Room database operations use parameterized bindings.

## Reporting a Vulnerability

If you discover a security vulnerability, please **do not** open a public issue. Instead, report it privately via GitHub Security Advisories (**Repository → Security → Advisories → Report a vulnerability**) with steps to reproduce and impact details. We aim to acknowledge reports within 48 hours.
