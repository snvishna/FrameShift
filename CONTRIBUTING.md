# Contributing to FrameShift

Thanks for helping improve FrameShift.

## Setup

- **JDK 21** (required by Robolectric for Android SDK 36) and the Android SDK with platform 36.
- Open the project in Android Studio, or use the Gradle wrapper from the command line.

## Development Workflow

1. Fork or branch from `main` using descriptive names (`feat/...`, `fix/...`, `docs/...`).
2. Keep changes focused and modular—avoid growing individual Compose or repository files beyond ~500 lines.
3. Add or update unit / Robolectric tests for any business logic, wallpaper engine, or UI state changes.
4. Run the full verification suite locally before opening a PR:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

`assembleRelease` runs R8; it catches shrinker problems that debug builds hide. CI runs the same commands on every pull request.

5. If you changed a screen, regenerate the README screenshots (see [docs/TESTING.md](docs/TESTING.md)).
6. Add a line under *Unreleased* in [CHANGELOG.md](CHANGELOG.md) for user-visible changes.

## Coding & Play Policy Standards

- **Kotlin & Jetpack Compose:** Use `ViewModel` + `StateFlow` + `collectAsStateWithLifecycle()`. Never perform I/O or bitmap decoding on the main thread.
- **Permissions Minimization:** Never add broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`). Always use Android Photo Picker or Storage Access Framework.
- **Security Hygiene:** Never hardcode API keys or secrets, and confine local file operations inside `context.filesDir/albums/` (or `noBackupFilesDir/share_staging/` for share batches).
- **Storage:** Store photos only through `PhotoStore.storeOwned()` and run `StorageBudget.enforce()` after any new import path, so sizing, duplicates and the storage limit apply everywhere.
- **Accessibility & Edge-to-Edge:** Preserve `enableEdgeToEdge()`, `WindowInsets.safeDrawing`, 48dp minimum touch targets, `contentDescription`s, and `Modifier.testTag()` identifiers.

## Commit Style

Prefer Conventional Commits:
- `feat(wallpaper): add smart upper-third portrait crop bias`
- `fix(sync): debounce rapid ContentObserver events`
- `test(engine): verify FLAG_LOCK isolation`
- `docs(architecture): document WorkManager battery constraints`
