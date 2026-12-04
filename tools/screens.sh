#!/usr/bin/env bash
# Draws the app's real screens to PNG without a device (Robolectric).
# Usage: tools/screens.sh [OUT_DIR]   (default: build/screens)
set -euo pipefail
cd "$(dirname "$0")/.."

CUADERNO_SCREENS=$(realpath -m "${1:-build/screens}")
export CUADERNO_SCREENS
gradle --no-daemon -q :app:testDebugUnitTest --tests 'com.cuaderno.app.ScreensTest' --tests 'com.cuaderno.app.NotebooksDesignTest' --tests 'com.cuaderno.app.LassoDesignTest' --tests 'com.cuaderno.app.PdfDesignTest' --tests 'com.cuaderno.app.CloudDesignTest' --tests 'com.cuaderno.app.BackupDesignTest' --tests 'com.cuaderno.app.BackupScreenTest' --tests 'com.cuaderno.app.ClaudeDesignTest' --tests 'com.cuaderno.app.LiveScreenTest'
ls "$CUADERNO_SCREENS"
