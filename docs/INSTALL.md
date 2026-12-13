# Installing FrameShift

FrameShift is distributed as an APK on the [Releases page](../../../releases/latest). It runs on **Android 7.0 (API 24) or newer**.

## Install

1. On your phone, open the [latest release](../../../releases/latest) and download **`FrameShift-vX.Y.Z.apk`** from the *Assets* list.
2. Open the downloaded file (from the download notification or **Files → Downloads**).
3. If Android asks, allow your browser or file manager to **install unknown apps**, then go back and tap **Install**.
4. If **Google Play Protect** shows a warning, choose **More details → Install anyway**. Play Protect warns about any app installed from outside the Play Store; release APKs are built from this repository's source by [GitHub Actions](../.github/workflows/release.yml).

## Verify the download (optional)

Each release includes `SHA256SUMS.txt`. On a computer:

```bash
sha256sum -c SHA256SUMS.txt --ignore-missing
```

## First-run setup

1. **Home** → **Choose folder** to pick a folder of photos (new photos added later are picked up automatically), or **Pick photos** to choose photos with the system photo picker. Later, add more from **Albums** → **Add photos**.
2. Your wallpaper starts changing right away, every 5 minutes. For intervals under 15 minutes, allow notifications when asked: Android requires a visible notification while the fast timer runs.
3. **Settings** → choose how often to change (5 seconds to 1 week) and where: Home & Lock with the same photo, with different photos, or only one of them.

## Updating

Install the newer APK the same way. Your albums and settings are kept, because every release is signed with the same key.

## Uninstalling

Uninstalling removes FrameShift's cached photo copies. Your original photos, in your folders or in Google Photos, are never modified or deleted.

## Troubleshooting

| Symptom | Fix |
|---|---|
| *App not installed* / *package conflicts* when updating | The installed copy was signed with a different key (for example a build from Android Studio). Uninstall it first, then install the release APK. |
| Wallpaper stops changing after a while | Some manufacturers aggressively stop background apps. Set FrameShift's battery usage to **Unrestricted** in **Settings → Apps → FrameShift → Battery**. See [dontkillmyapp.com](https://dontkillmyapp.com) for device-specific steps. |
| Changes pause when the screen is off | Expected: *Pause when screen is off* saves battery. Turn it off in **Settings** if you prefer. |
| *Google Photos Cloud Picker* sign-in fails | That optional mode needs an OAuth client configured for this app (see [README](../README.md#google-photos-picker-api-optional)). The **Google Photos** button using the system photo picker works without any setup. |
