# TV release procedure

The package name is `dev.peabeeess.tv`. Version 1.3.0 uses build 11. Increment both `versionCode` and `versionName` for each release. Ship a single signed, non-debuggable universal APK. Keep debug builds on separate test devices.

## Signing continuity

The encrypted PKCS#12 backup contains two private keys. The public [signing lineage](../signing/tv.lineage) links them. Keep the store in a durable private vault, its password under separate access control and a second encrypted backup. Verify restoration before retiring a build machine. Losing either key may strand existing installations. Never commit a keystore, include it in a workflow artifact or share it in logs.

| Android platform | Signing alias | SHA-256 certificate fingerprint |
| --- | --- | --- |
| API 23–32 | `legacy` (the v1.2.0 debug certificate) | `835da60ba26a53d9fc7f09be4538ff0fb8706b1cd337db668449cc54eb898ef0` |
| API 33+ | `release` | `08d8f046a3a8bc5ca306368a002f0cfdc8bbfe7cfbbed469b381346207145737` |

Android 13 and later use [APK signing key rotation](https://developer.android.com/tools/apksigner). Older TVs still require the original private key. Protect every historical copy of that keystore. A newly generated debug key cannot substitute for it. The release variant disables debugging on all supported versions.

## One-time Actions setup

1. Review the signing script and [workflow](../.github/workflows/android.yml). Restrict the GitHub environment named `release` to version tags matching `v*.*.*`. Restrict who can create tags or change the release workflow. Use required reviewers where available.
2. From a trusted computer with an authenticated GitHub CLI and a JDK, run `bash tools/configure-signing.sh /vault/tv.p12 /secure/store.pass`. It sets the environment secrets `TV_KEYSTORE_B64` and `TV_STORE_PASSWORD` using standard input. Base64 is an encoding. Treat both secrets as sensitive.
3. Confirm both names are present using `gh secret list --env release --repo darvilp/PeaBeeEss-kids`. Ordinary builds and pull requests require neither secret. If credentials are unavailable, the signing job fails without publishing.

## Build and verify

After review and merge, tag the tested commit on main as `vX.Y.Z`. Push that single tag. The workflow tests both variants, runs lint, builds the unsigned APK, signs in a separate job and verifies both platform certificates before publishing a release. Check the GitHub asset digest and exact tag target.

For a manual release on a trusted Linux machine, use JDK 21 and Android build-tools 36.0.0. Disable shell tracing. Replace both paths with locations outside the checkout.

```bash
./gradlew testDebugUnitTest testReleaseUnitTest lintDebug assembleRelease
TV_KEYSTORE=/vault/tv.p12 TV_STORE_PASSWORD="$(cat /secure/store.pass)" \
  bash tools/sign-release.sh 1.3.0
```

The script checks the package, version, debug flag and both signing identities. Keep the printed APK digest with the release. Upload only the verified APK.
