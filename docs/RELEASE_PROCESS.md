# Release Process

Releases are built, signed and published by GitHub Actions ([`release.yml`](../.github/workflows/release.yml)) when a version tag is pushed. Nobody builds release APKs on a laptop.

## One-time setup: release signing key

Android only installs an update over an existing install when both are signed with the **same key**. Every release must therefore be signed with one long-lived key, which lives in GitHub Actions secrets.

Run once, on a machine with a JDK and an authenticated [GitHub CLI](https://cli.github.com/):

```bash
scripts/setup-release-signing.sh
```

The script generates a 4096-bit RSA key in `~/.frameshift-signing/` (outside the repository) and uploads these repository secrets:

| Secret | Contents |
|---|---|
| `KEYSTORE_BASE64` | The PKCS12 keystore, base64-encoded |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password (same as the store password for PKCS12) |
| `KEY_ALIAS` | Key alias (`upload`) |

> **Back up the keystore and password immediately** (a password manager works well). GitHub secrets cannot be read back. If the key is lost, installed copies of FrameShift can never be updated; users would have to uninstall and lose their albums and settings.

The Release workflow fails with an explicit error if any secret is missing, rather than silently publishing an APK signed with a throwaway key.

## Cutting a release

1. **Bump the version** in [`gradle.properties`](../gradle.properties):
   ```properties
   frameshift.versionName=2.2.0
   ```
   `versionCode` is derived automatically (`2.2.0` → `20200`), so it can never be forgotten or go backwards.
2. **Update [`CHANGELOG.md`](../CHANGELOG.md):** move the *Unreleased* entries under a new `## [2.2.0] - YYYY-MM-DD` heading. This section becomes the GitHub Release notes verbatim.
3. Merge to `main` through a pull request (CI must be green).
4. **Publish**, in either of two ways:
   - **From the browser (no tools needed):** open the repository's **Actions** tab, choose **Release**, click **Run workflow**, keep the branch on `main`, and click **Run workflow** again. The workflow creates the tag `v` + `frameshift.versionName` on the current `main` commit. It refuses if that tag already exists.
   - **From a terminal:**
     ```bash
     git checkout main && git pull
     git tag -a v2.2.0 -m "FrameShift 2.2.0"
     git push origin v2.2.0
     ```

The workflow then:

1. Refuses to continue if the tag does not equal `v` + `frameshift.versionName`.
2. Runs the unit/Robolectric test suite and release lint.
3. Builds the R8-minified, signed APK and Play-ready AAB.
4. Verifies the APK signature with `apksigner`.
5. Publishes a GitHub Release with:
   - `FrameShift-vX.Y.Z.apk` — for direct installs
   - `FrameShift-vX.Y.Z.aab` — for Google Play
   - `FrameShift-vX.Y.Z-r8-mapping.txt` — to deobfuscate crash stack traces from that build
   - `SHA256SUMS.txt`

## Versioning policy

[Semantic Versioning](https://semver.org/): **MAJOR** for changes that break user data or settings, **MINOR** for features, **PATCH** for fixes. Minor and patch must each stay below 100 (required by the `versionCode` scheme).

## Fixing a bad release

Never re-use or move a published tag; devices may already have that build. Ship a new patch version instead. To pull a broken build from the Releases page, mark it as a pre-release or delete the release (not the tag) in the GitHub UI.

## Distributing through Google Play (optional)

Upload `FrameShift-vX.Y.Z.aab` in **Play Console → Testing → Internal testing**, add testers' Google accounts, and share the opt-in link. Enroll in **Play App Signing** and register this repository's key as the *upload* key. The Google Photos Picker API OAuth client must then also allow the SHA-1 of Play's *app signing* key (shown in Play Console).
