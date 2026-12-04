#!/usr/bin/env bash
set -euo pipefail

chmod +x ./gradlew
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk_root" ]]; then
  echo 'An Android SDK is required to publish all nine GdxUI libraries.' >&2
  exit 1
fi

if command -v sdkmanager >/dev/null 2>&1; then
  sdk_manager="$(command -v sdkmanager)"
elif [[ -x "$sdk_root/cmdline-tools/latest/bin/sdkmanager" ]]; then
  sdk_manager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"
elif [[ -x "$sdk_root/tools/bin/sdkmanager" ]]; then
  sdk_manager="$sdk_root/tools/bin/sdkmanager"
else
  sdk_manager="$(find "$sdk_root/cmdline-tools" -name sdkmanager -type f -print -quit)"
  if [[ -z "$sdk_manager" ]]; then
    echo 'Android SDK command-line tools (sdkmanager) are missing.' >&2
    exit 1
  fi
fi

# Limit affirmative answers to Android SDK license prompts. Accepting them is
# required by AGP when it installs the compileSdk/build-tools packages below.
set +o pipefail
yes | "$sdk_manager" --sdk_root="$sdk_root" --licenses >/dev/null
license_status=${PIPESTATUS[1]}
set -o pipefail
if [[ "$license_status" -ne 0 ]]; then
  exit "$license_status"
fi
"$sdk_manager" --sdk_root="$sdk_root" 'platforms;android-35' 'build-tools;35.0.0'
