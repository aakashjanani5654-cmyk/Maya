#!/usr/bin/env sh
# Minimal pinned Gradle bootstrap for environments that require ./gradlew.
# Downloads the official Gradle 8.5 binary distribution on first run.
set -eu
VERSION="8.5"
HOME_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}"
DIST="$HOME_DIR/jarvis-gradle/gradle-$VERSION"
ZIP="$HOME_DIR/jarvis-gradle/gradle-$VERSION-bin.zip"
if [ ! -x "$DIST/bin/gradle" ]; then
  mkdir -p "$HOME_DIR/jarvis-gradle"
  if [ ! -f "$ZIP" ]; then
    if command -v curl >/dev/null 2>&1; then
      curl -fL "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip" -o "$ZIP"
    else
      wget -O "$ZIP" "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip"
    fi
  fi
  unzip -q -o "$ZIP" -d "$HOME_DIR/jarvis-gradle"
fi
exec "$DIST/bin/gradle" "$@"
