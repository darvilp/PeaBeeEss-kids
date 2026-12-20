# GitHub updates on Android TV

Version 0.2.0 adds the updater. Install it once over the existing debug build using the same signing key. If you have multiple devices connected, set `ANDROID_SERIAL` to the TV shown by `adb devices`.

```sh
adb install -r PeaBeeEss-Kids-TV-0.2.0-debug.apk
```

## Connect this private repository

1. On a trusted computer, [create a fine-grained GitHub token](https://github.com/settings/personal-access-tokens/new). Set an expiration, select only **darvilp/PeaBeeEss-kids**, and choose **Contents → Read-only**. Leave other optional permissions off. This grants read access to repository contents, including source. [GitHub documents the required release permissions](https://docs.github.com/en/rest/releases/releases#get-the-latest-release).
2. From the project checkout, run the command below in Bash with ADB connected to the TV. Paste the token into the hidden prompt. Keep it out of chat, command arguments, build settings and Git.
3. On the TV, select **Check for updates**. The private repository may have no published releases yet. A branch push or a CI artifact alone will not appear.

```sh
bash tools/github-updates.sh enable
```

The helper uses `run-as` and requires a debuggable installation. It stores the token in a private, owner-readable file in the app’s no-backup directory. The file is not encrypted by this app. Only use this on a trusted TV. Anyone with authorized ADB access to this debug build can read the token. The app sends it to the GitHub API only, never to the release download redirect or PBS. Without a token, update checks stay offline.

To rotate the token, repeat setup and revoke the old token. To disconnect, run `bash tools/github-updates.sh disable` and [revoke the token on GitHub](https://github.com/settings/personal-access-tokens).

## Apply an update

After setup the app checks at launch at most once every 24 hours. The button lets you check immediately. Checks do not start playback or interrupt an episode. Select **Download** for a newer version, then **Install** once verification finishes. Android handles confirmation and any installation restrictions. If the TV blocks installation, you can use `adb install -r` with the verified APK instead.

## Prepare a compatible release

- Increment both `versionCode` and `versionName` in `app/build.gradle.kts`. Use numeric versions such as `0.2.1`. Run `./gradlew testDebugUnitTest assembleDebug`.
- Keep the package ID `dev.peabeeess.tv` and use the **same signing key** as the installed build. A fresh debug keystore on another computer or CI runner usually produces an incompatible signature. Preserve the existing key securely outside Git. Check the signing certificate with `apksigner verify --print-certs`.
- Publish a stable release on the private repository, mark it latest, and use the matching tag, for example `v0.2.1`. Attach exactly one universal APK up to 128 MiB. Keep tokens and playback files out of release assets.
- The app checks the download length, GitHub SHA-256 digest when supplied, package ID, version name, increasing version code and signing certificate. Drafts and prereleases are excluded. A failed check never launches the installer.
