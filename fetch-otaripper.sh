#!/usr/bin/env bash
# Fetch the official otaripper Android ARM64 release binary and install it
# into app/src/main/jniLibs as libotaripper.so.
#
# otaripper source is NOT vendored in this repo — it lives at
# https://github.com/syedinsaf/otaripper and publishes CI-built NDK binaries
# (aarch64-linux-android, standard system linkage; not Termux-specific).
# The app execs this binary from nativeLibraryDir via OtaripperRunner.
#
# Usage:
#   ./fetch-otaripper.sh            # fetch the LATEST release
#   ./fetch-otaripper.sh 3.8.0      # pin a specific version
#
# The download is always verified against the release's checksums.txt
# (sha256) before anything is installed. The FULL binary (default features,
# incl. "remote"/reqwest HTTP streaming) is used — the app supports URL
# inputs.
set -euo pipefail
cd "$(dirname "$0")"

REPO="syedinsaf/otaripper"
API="https://api.github.com/repos/${REPO}/releases/latest"
ARG="${1:-latest}"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

if [ "$ARG" = "latest" ]; then
  echo "Resolving latest release from ${API}…"
  curl -fsSL -H "Accept: application/vnd.github+json" -o "${TMP}/latest.json" "$API"
  TAG="$(tr -d '\n\r' < "${TMP}/latest.json" | grep -o '"tag_name":[[:space:]]*"[^"]*"' | head -1 | sed 's/.*:[[:space:]]*"//; s/"$//')"
  if [ -z "$TAG" ]; then
    echo "ERROR: could not resolve latest release tag from the GitHub API" >&2
    exit 1
  fi
  ZIP_URL="$(tr -d '\n\r' < "${TMP}/latest.json" | grep -o '"browser_download_url":[[:space:]]*"[^"]*-android-arm64\.zip"' | head -1 | sed 's/.*:[[:space:]]*"//; s/"$//')"
  if [ -z "$ZIP_URL" ]; then
    echo "ERROR: latest release (${TAG}) has no android-arm64 asset" >&2
    exit 1
  fi
  VERSION="${TAG#v}"
else
  VERSION="${ARG#v}"
  TAG="v${VERSION}"
  ZIP_URL="https://github.com/${REPO}/releases/download/${TAG}/otaripper-${VERSION}-android-arm64.zip"
fi

ZIP="otaripper-${VERSION}-android-arm64.zip"
BASE="https://github.com/${REPO}/releases/download/${TAG}"

echo "Fetching ${ZIP} (${TAG})…"
curl -fL --retry 3 -o "${TMP}/${ZIP}" "$ZIP_URL"
curl -fL --retry 3 -o "${TMP}/checksums.txt" "${BASE}/checksums.txt"

echo "Verifying sha256 against checksums.txt…"
EXPECTED="$(awk -v f="$ZIP" '$2 == f {print $1}' "${TMP}/checksums.txt")"
if [ -z "$EXPECTED" ]; then
  echo "ERROR: no checksum entry for ${ZIP} in checksums.txt" >&2
  exit 1
fi
ACTUAL="$(sha256sum "${TMP}/${ZIP}" | awk '{print $1}')"
if [ "$EXPECTED" != "$ACTUAL" ]; then
  echo "ERROR: checksum mismatch for ${ZIP}" >&2
  echo "  expected: ${EXPECTED}" >&2
  echo "  actual:   ${ACTUAL}" >&2
  exit 1
fi
echo "Checksum OK: ${ACTUAL}"

echo "Extracting full binary…"
unzip -j -o "${TMP}/${ZIP}" "otaripper" -d "${TMP}"

# Sanity: must be an ELF executable (official CI builds strip it).
if ! LC_ALL=C head -c 4 "${TMP}/otaripper" | LC_ALL=C grep -q "ELF"; then
  echo "ERROR: extracted 'otaripper' is not an ELF binary" >&2
  exit 1
fi
if command -v readelf >/dev/null 2>&1; then
  readelf -h "${TMP}/otaripper" | grep -q "AArch64" || {
    echo "ERROR: extracted binary is not AArch64" >&2
    exit 1
  }
fi

DEST="app/src/main/jniLibs/arm64-v8a/libotaripper.so"
mkdir -p "$(dirname "${DEST}")"
cp "${TMP}/otaripper" "${DEST}"
chmod 755 "${DEST}"
echo "Installed otaripper v${VERSION} -> ${DEST}"
