# Contributing to FrameShift

Thank you for contributing to **FrameShift**! We hold this codebase to high engineering, privacy, and UX standards.

## Development Workflow

1. Fork or branch from `main` using descriptive names (`feat/...`, `fix/...`, `docs/...`).
2. Keep changes focused and modular—avoid growing individual Compose or repository files beyond ~500 lines.
3. Add or update unit / Robolectric tests for any business logic, wallpaper engine, or UI state changes.
4. Run the full verification suite locally before opening a PR:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintVitalRelease
```

## Coding & Play Policy Standards

- **Kotlin & Jetpack Compose:** Use `ViewModel` + `StateFlow` + `collectAsStateWithLifecycle()`. Never perform I/O or bitmap decoding on the main thread.
- **Permissions Minimization:** Never add broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`). Always use Android Photo Picker or Storage Access Framework.
- **Security Hygiene:** Never hardcode API keys or log OAuth tokens. Validate external URLs against strict HTTPS host allowlists and confine local cache file operations inside `context.filesDir/albums/`.
- **Accessibility & Edge-to-Edge:** Preserve `enableEdgeToEdge()`, `WindowInsets.safeDrawing`, 48dp minimum touch targets, `contentDescription`s, and `Modifier.testTag()` identifiers.

## Commit Style

Prefer Conventional Commits:
- `feat(wallpaper): add smart upper-third portrait crop bias`
- `fix(sync): debounce rapid ContentObserver events`
- `test(engine): verify FLAG_LOCK isolation`
- `docs(architecture): document WorkManager battery constraints`
