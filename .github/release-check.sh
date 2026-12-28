#!/usr/bin/env bash
# What the release app is allowed to contain. Money keeps everything on the phone and holds no
# internet permission, so the release build must carry no HTTP client, analytics, crash reporting
# or ad library, no INTERNET permission, and nothing beyond the short list below.
#
#   bash .github/release-check.sh path/to/app-release.apk
set -uo pipefail

APK="${1:?usage: release-check.sh app-release.apk}"
status=0

echo "::group::libraries in the release build"
deps="$(./gradlew -q :app:dependencies --configuration releaseRuntimeClasspath)" || {
  echo "::error::Could not list the release build's libraries"; exit 1; }
# group:artifact prefixes that send data somewhere or fetch it on their own.
forbidden='com\.squareup\.okhttp3|com\.squareup\.retrofit2|io\.ktor|com\.android\.volley|com\.google\.firebase:firebase-(analytics|crashlytics|perf|messaging|config|inappmessaging)|com\.google\.android\.gms:play-services-(ads|analytics|measurement)|com\.facebook\.|com\.mixpanel|com\.amplitude|com\.appsflyer|com\.adjust\.|io\.sentry|com\.bugsnag|com\.segment'
found="$(echo "$deps" | grep -oE "($forbidden)[^ ]*" | sort -u)"
if [ -n "$found" ]; then
  echo "::error::The release build includes libraries that send data off the phone:"
  echo "$found"
  status=1
else
  echo "No HTTP client, analytics, crash reporting or ad library."
fi
# ML Kit's on-device text reader brings Google's usage logging transport with it. It is not ours
# to remove from here, and it cannot send anything without the internet permission, so it is
# reported rather than failed; see docs/RELEASE.md.
transport="$(echo "$deps" | grep -oE 'com\.google\.android\.datatransport:[a-z-]+' | sort -u)"
if [ -n "$transport" ]; then
  echo "::warning::ML Kit brings Google's usage-logging transport: $(echo "$transport" | tr '\n' ' ')"
fi
echo "::endgroup::"

echo "::group::permissions in the release build"
tools="$(ls -d "${ANDROID_HOME:-$ANDROID_SDK_ROOT}"/build-tools/* | sort -V | tail -n 1)"
perms="$("$tools/aapt2" dump permissions "$APK" | grep -oE "uses-permission[^:]*: name='[^']+'" | sed -E "s/.*name='([^']+)'/\1/" | sort -u)"
[ -n "$perms" ] || { echo "::error::Could not read the release APK's permissions"; exit 1; }
echo "$perms"
# The app tells people it has no internet permission. A library can add one without anybody
# declaring it, so this is checked by name as well as by the list.
if grep -qx 'android.permission.INTERNET' <<<"$perms"; then
  echo "::error::The release build holds the internet permission; the app says it does not"
  status=1
fi
allowed='^(android\.permission\.(POST_NOTIFICATIONS|RECEIVE_BOOT_COMPLETED|PACKAGE_USAGE_STATS|WAKE_LOCK|FOREGROUND_SERVICE|FOREGROUND_SERVICE_SPECIAL_USE)|com\.moneytracker\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)$'
extra="$(echo "$perms" | grep -vE "$allowed" || true)"
if [ -n "$extra" ]; then
  echo "::error::The release build asks for permissions outside the allowed list:"
  echo "$extra"
  status=1
else
  echo "Only the allowed permissions."
fi
echo "::endgroup::"

echo "::group::signature"
# Read the whole output first: grep -q stops reading early, and under pipefail the cut-off
# apksigner would make a signed APK look unsigned.
# A here-string, not a pipe: nothing can be cut off. Newer apksigner versions word the signer
# line in more than one way ("Signer #1 certificate DN", "Signer (minSdkVersion=...) certificate
# DN"), so look for the part they share.
if certs="$("$tools/apksigner" verify --print-certs "$APK" 2>&1)" && grep -q 'certificate DN' <<<"$certs"; then
  echo "Signed."
else
  echo "$certs" | head -20
  echo "::error::The release APK is not signed"
  status=1
fi
echo "::endgroup::"
exit $status
