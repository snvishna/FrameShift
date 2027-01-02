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

1. **Home** → **Choose folder** to pick a folder of photos (new photos added later are picked up automatically), or **Pick photos** to choose photos with the system photo picker. Later, add more from **Albums** → **Add photos**, or share them from any app (below).
2. Your wallpaper starts changing right away, every 5 minutes. For intervals under 15 minutes, allow notifications when asked: Android requires a visible notification while the fast timer runs.
3. **Settings** → choose how often to change (5 seconds to 1 week) and where: Home & Lock with the same photo, with different photos, or only one of them.

## Adding photos by sharing

In Gallery, Google Photos, Camera or Files, select one or more photos, tap **Share** and choose **FrameShift**. Pick an album (or **New album**) in the sheet that opens; the photos are added in the background. On Android 10 and later your most-used albums also appear directly in the share menu, so one tap adds the photos.

FrameShift keeps its own copy of shared and picked photos, so you can delete the originals afterwards. Its copy is sized for your screen, not an archive: keep the full-size photo in your gallery if you may want it later, and **star** the copy in FrameShift so the storage limit never removes it. Photos in a *linked folder* are read where they are, so deleting one from the folder removes it from FrameShift too.

## Moving photos between albums

Open an album and long-press a photo to start selecting; tap more photos (or **Select all**), then tap **Move** and choose another album or **New album**. To move just one photo, tap it and use the move button in its preview. Stars come along. Photos from a linked folder can't be moved: they always belong to that folder's album.

## Storage

**Settings → Storage** shows how much space FrameShift's photos use. **Auto** (the default) removes the oldest photos only when your phone runs low on space; **Custom** sets a limit from 200 MB to 5 GB. Starred photos and the photos on your screens are never removed. **Keep original photos** stores photos exactly as you add them, using more space.

## Updating

Install the newer APK the same way. Your albums, photos and settings are kept, because every release is signed with the same key. After updating from 2.3 or earlier, FrameShift shrinks the photos it already stored, and removes its old copies of linked folders, once in the background while the battery isn't low.

## Uninstalling

On Android 10 and later, Android asks whether to **Keep app data** when you uninstall FrameShift. Tick it to have your albums, photos, stars and settings back when you reinstall a release APK. Otherwise uninstalling deletes FrameShift's photos and albums. Your original photos, in your folders, gallery or Google Photos, are never modified or deleted.

## Keep it running in the background

FrameShift changes your wallpaper in the background, often for months without being opened. Two Android settings decide whether that keeps working. Once your wallpaper starts changing, the app shows a card on **Home** with a button for each, and both stay available under **Settings → Keep it running**:

1. **Unrestricted battery:** App info → **Battery** (or *App battery usage*) → **Unrestricted**. On newer phones, tap **Allow background usage** first. Without it, Android may postpone changes, especially overnight or if you rarely open the app.
2. **Don't pause if unused:** App info → turn off **Manage app if unused** (called *Pause app activity if unused* on older versions). Without it, Android stops the app after a few months without it being opened.

Some phone makers (Samsung, Xiaomi, OnePlus, Huawei and others) add their own battery limits on top of Android's. If changes still stop, look up your phone on [dontkillmyapp.com](https://dontkillmyapp.com).

## Troubleshooting

| Symptom | Fix |
|---|---|
| *App not installed* / *package conflicts* when updating | The installed copy was signed with a different key (for example a build from Android Studio). Uninstall it first, then install the release APK. |
| Wallpaper stops changing after a while | Some manufacturers aggressively stop background apps. Set FrameShift's battery usage to **Unrestricted** in **Settings → Apps → FrameShift → Battery**. See [dontkillmyapp.com](https://dontkillmyapp.com) for device-specific steps. |
| Changes pause when the screen is off | Expected: *Pause when screen is off* saves battery. Turn it off in **Settings** if you prefer. |
| Shared photos don't appear | Only images are accepted. Large shares are added in the background; check the *Photo imports* notification. A photo the album already has is skipped. |
| Albums don't appear in the share menu | Direct Share targets need Android 10+ and appear once you have albums. On older Android versions, choose **FrameShift** and pick the album in the sheet. |
| Older photos disappeared | The storage limit removed them to make room. Raise the limit or switch to **Auto** in **Settings → Storage**, and star photos you want to keep. |
