#!/usr/bin/env bash
# Builds the signed APK on this PC and publishes it as a GitHub Release, which
# is what the installed app offers as an update (kit/Updater.kt).
#
# The version is the number of commits on main: it only goes up, and Android
# refuses to install a lower one over a higher one. The key is read from
# ~/.config/cuaderno/signing: on the PC, or on GitHub from two repository
# secrets (.github/workflows/release.yml, run from the Actions tab or the API).
#
# Needs java 17, gradle 8.9 and ANDROID_HOME in the environment (see CLAUDE.md).
# Usage: tools/release.sh            build, check and publish
#        tools/release.sh --solo-apk OUT   build and check only, copy the APK to OUT
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f "$HOME/.config/cuaderno/signing/cuaderno.jks" ] || { echo "no signing key in ~/.config/cuaderno/signing"; exit 1; }
VERSION=$(git rev-list --count HEAD)

if [ "${1:-}" != "--solo-apk" ]; then
    [ "$(git rev-parse --abbrev-ref HEAD)" = "main" ] || { echo "releases are cut from main"; exit 1; }
    [ -z "$(git status --porcelain)" ] || { echo "uncommitted changes"; exit 1; }
    git fetch -q origin main
    [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "main is not pushed"; exit 1; }
fi

gradle --no-daemon -q test assembleDebug -Pvcode="$VERSION" -Pvname="$VERSION"

APK=app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$APK" | grep -q "CN=Cuaderno" \
    || { echo "the APK is not signed with the Cuaderno key"; exit 1; }

if [ "${1:-}" = "--solo-apk" ]; then
    cp "$APK" "$2"
    echo "v$VERSION -> $2"
    exit 0
fi

OUT=$(mktemp -d)
cp "$APK" "$OUT/cuaderno.apk"
gh release create "v$VERSION" "$OUT/cuaderno.apk" --title "v$VERSION" --notes "$(git log -1 --format=%s)"
rm -rf "$OUT"
echo "released v$VERSION"
