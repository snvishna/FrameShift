# Security Policy

## Security & Privacy Architecture

FrameShift is engineered around least-privilege access and strict trust boundaries:

- **Zero Broad Storage Access:** Local folders and photos are accessed strictly through Android's user-consented Storage Access Framework (`OpenDocumentTree`) and Photo Picker (`PickMultipleVisualMedia`).
- **Strict HTTPS Host Allowlists:** Google Photos Picker URIs and media download URLs are validated against trusted HTTPS Google domains (`photos.google.com`, `photospicker.googleapis.com`, `*.googleusercontent.com`) with HTTP redirects disabled (`followRedirects(false)`) before attaching OAuth Bearer tokens.
- **No Credential Persistence or Logging:** OAuth access tokens remain in memory only and are never written to disk or logged.
- **Canonical Path Confinement:** All cached album files are validated via `File.canonicalPath` boundaries strictly inside `context.filesDir/albums/` before write or delete operations.
- **Parameterized Persistence:** All Room database operations use parameterized bindings.

## Reporting a Vulnerability

If you discover a security vulnerability, please **do not** open a public issue. Instead, report it privately via GitHub Security Advisories (**Repository → Security → Advisories → Report a vulnerability**) with steps to reproduce and impact details. We aim to acknowledge reports within 48 hours.
