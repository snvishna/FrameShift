#!/usr/bin/env bash
#
# One-time setup: creates the FrameShift release signing key and stores it as GitHub Actions
# secrets so the Release workflow can sign APKs/AABs.
#
# Why this matters: Android only installs an update if it is signed with the same key as the
# installed app. Every release must therefore be signed with this one key, forever.
#
# Requirements: JDK (keytool), GitHub CLI (gh) authenticated with access to this repository.
#
# Usage:  scripts/setup-release-signing.sh [output-dir]
#
# The keystore is written OUTSIDE the repository (default: ~/.frameshift-signing). Back it up and
# its passwords in a password manager. If it is lost, existing users can no longer receive updates.
set -euo pipefail

out_dir="${1:-$HOME/.frameshift-signing}"
keystore="$out_dir/frameshift-release.jks"
alias_name="upload"

for tool in keytool gh openssl base64; do
  command -v "$tool" >/dev/null || { echo "error: '$tool' is required but not installed." >&2; exit 1; }
done
gh auth status >/dev/null 2>&1 || { echo "error: run 'gh auth login' first." >&2; exit 1; }

if [ -e "$keystore" ]; then
  echo "error: $keystore already exists. Refusing to overwrite a signing key." >&2
  exit 1
fi

mkdir -p "$out_dir"
chmod 700 "$out_dir"

# PKCS12 keystores use one password for the store and the key.
password="$(openssl rand -base64 32 | tr -d '/+=' | cut -c1-32)"

keytool -genkeypair -v \
  -keystore "$keystore" -storetype PKCS12 \
  -alias "$alias_name" -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass "$password" -keypass "$password" \
  -dname "CN=FrameShift, O=FrameShift"

printf '%s\n' "$password" > "$out_dir/password.txt"
chmod 600 "$keystore" "$out_dir/password.txt"

echo "Uploading secrets to GitHub..."
base64 < "$keystore" | tr -d '\n' | gh secret set KEYSTORE_BASE64
printf '%s' "$password" | gh secret set STORE_PASSWORD
printf '%s' "$password" | gh secret set KEY_PASSWORD
printf '%s' "$alias_name" | gh secret set KEY_ALIAS

cat <<MSG

Done. Release signing is configured.

  Keystore:  $keystore
  Password:  $out_dir/password.txt

BACK UP BOTH FILES NOW (e.g. in a password manager). They are not in the repository, and GitHub
secrets cannot be read back. Losing them means existing installs cannot be updated.

Certificate fingerprint (useful for Google OAuth client setup):
MSG
keytool -list -v -keystore "$keystore" -storepass "$password" -alias "$alias_name" | grep -E 'SHA1:|SHA256:'
