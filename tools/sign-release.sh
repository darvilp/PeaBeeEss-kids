#!/usr/bin/env bash
# Sign a single universal release APK. No private material is stored in the checkout.
set -euo pipefail
set +x
umask 077
: "${ANDROID_HOME:?Android SDK required}"
: "${TV_KEYSTORE:?Path to the private PKCS12 store required}"
: "${TV_STORE_PASSWORD:?Set TV_STORE_PASSWORD outside the checkout}"
version=${1:?Expected version such as 1.3.0}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 2
source_apk=${2:-app/build/outputs/apk/release/app-release-unsigned.apk}
destination=${3:-PeaBeeEss-Kids-TV-$version.apk}
tools="$ANDROID_HOME/build-tools/36.0.0"
signer="$tools/apksigner"
lineage="$(dirname "$0")/../signing/tv.lineage"
manifest=$("$tools/aapt" dump badging "$source_apk")
grep -Fq "package: name='dev.peabeeess.tv'" <<<"$manifest"
grep -Fq "versionName='$version'" <<<"$manifest"
if grep -q '^application-debuggable' <<<"$manifest"; then
    echo 'Refusing to sign a debuggable APK.' >&2
    exit 1
fi
# This particular lineage preserves app data and the signature permission
# declared by AndroidX. Losing either capability breaks upgrades on API 33+.
echo "139e309ab5115cd32aa0f23cec4c5af61eab9058b483615e5a4988e890f73515  $lineage" | sha256sum -c -
store=(--ks "$TV_KEYSTORE" --ks-pass env:TV_STORE_PASSWORD)
"$signer" sign --out "$destination" --v4-signing-enabled false --debuggable-apk-permitted false \
    --lineage "$lineage" --rotation-min-sdk-version 33 \
    "${store[@]}" --ks-key-alias legacy --next-signer "${store[@]}" --ks-key-alias release "$source_apk"
# Verify the identity Android sees on each side of the rotation boundary.
verify_range() {
    local certificates
    certificates=$("$signer" verify --min-sdk-version "$1" --max-sdk-version "$2" --verbose --print-certs "$destination")
    grep -Fx "$3 certificate SHA-256 digest: $4" <<<"$certificates"
}
verify_range 23 32 "Signer #1" 835da60ba26a53d9fc7f09be4538ff0fb8706b1cd337db668449cc54eb898ef0
verify_range 33 36 "Signer (minSdkVersion=33, maxSdkVersion=2147483647)" 08d8f046a3a8bc5ca306368a002f0cfdc8bbfe7cfbbed469b381346207145737
sha256sum "$destination"
