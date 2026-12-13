# Release & Distribution Process

FrameShift ships with automated GitHub Actions pipelines for continuous integration and versioned APK/AAB releases.

---

## 1. Versioning Checklist

Before cutting a release, update `app/build.gradle.kts`:
- Increment `versionCode` by `1` (strictly monotonic integer required by Android and Google Play).
- Update `versionName` using Semantic Versioning (e.g., `"2.0.0"`, `"2.1.0"`).
- Document user-facing changes under the new version heading in [`CHANGELOG.md`](../CHANGELOG.md).

---

## 2. Automated GitHub Release (APK Built & Attached)

When you push a version tag matching `v*` (for example `v2.0.0`), [`.github/workflows/release.yml`](../.github/workflows/release.yml) automatically:

1. Runs `./gradlew :app:testDebugUnitTest` (release is blocked if any test fails).
2. Builds the installable APK (and AAB if release signing secrets are configured).
3. Generates `SHA256SUMS.txt` for artifact integrity verification.
4. Creates a GitHub Release with release notes and attaches the APK directly to the **Releases** page.

```bash
git tag -a v2.0.0 -m "Release v2.0.0"
git push origin v2.0.0
```

You can also trigger a release build manually from the GitHub **Actions → Release → Run workflow** tab.

---

## 3. Optional: Configuring Signed Release Builds in GitHub Secrets

To publish signed release APKs and Play-ready AAB bundles directly from GitHub Actions, add these **Repository Secrets** under **GitHub → Settings → Secrets and variables → Actions**:

| Secret Name | Description |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for alias `upload` |

If these secrets are not yet configured, the Release workflow automatically falls back to building and attaching a signed debug APK (`FrameShift-<tag>-debug.apk`) so you still get an immediately installable APK on every GitHub Release.

---

## 4. Sharing Privately with Family

- **Recommended (Google Play Internal Testing):** Upload the signed `.aab` to **Google Play Console → Testing → Internal testing**, add your family members' Gmail accounts to the tester list, and share the opt-in Play Store URL for automatic Play Store updates.
- **Direct Install:** Share the `.apk` downloaded from your GitHub Release (or AI Studio export menu) via Google Drive or Quick Share.
