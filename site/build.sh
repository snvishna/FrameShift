#!/usr/bin/env bash
# Puts the website together in _site: the page, plus the screenshots, photos, logo and fonts it
# shares with the README, the store listing and the app. Open _site/index.html to preview it.
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf _site
mkdir -p _site/img _site/font
cp site/index.html _site/
cp -R site/video _site/
cp docs/screenshots/{home,lock-screen,album,photo}.webp docs/screenshots/wallpapers/*.webp _site/img/
cp docs/sample-photos/stag.webp _site/img/stag-original.webp
cp docs/brand/{icon,mark}.svg fastlane/metadata/android/en-US/images/icon.png _site/img/
cp fastlane/metadata/android/en-US/images/featureGraphic.png _site/img/share.png
cp app/src/main/res/font/{playfair_display,plus_jakarta_sans}.ttf _site/font/
