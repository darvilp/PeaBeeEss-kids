# GitHub updates on Android TV

The updater is available in Settings. Install the first build directly using the same signing key as any existing installation. If you have multiple devices connected, set `ANDROID_SERIAL` to the TV shown by `adb devices`.

```sh
adb install -r PeaBeeEss-Kids-TV-1.1.0.apk
```

## Connect this private repository

1. On a trusted computer, [create a fine-grained GitHub token](https://github.com/settings/personal-access-tokens/new). Set an expiration, select only **darvilp/PeaBeeEss-kids**, and choose **Contents → Read-only**. Leave other optional permissions off. This grants read access to repository contents, including source. [GitHub documents the required release permissions](https://docs.github.com/en/rest/releases/releases#get-the-latest-release).
2. From the project checkout, run the command below in Bash with ADB connected to the TV. Paste the token into the hidden prompt. Keep it out of chat, command arguments, build settings and Git.
3. On the TV, select **Settings → Check for updates**. A branch push or a CI artifact alone will not appear.

```sh
bash tools/github-updates.sh enable
```

For a TV, use the fine-grained personal token described above. The helper accepts `github_pat_` credentials only. GitHub Actions issues a different, short-lived installation token. The published v1.0.0 and v1.1.0 clients reject the punctuation in the newer installation token format before making a request. The current source accepts that format for isolated emulator tests. [GitHub describes the two token types](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/about-authentication-to-github).

The helper uses `run-as` and requires a debuggable installation. It stores the token in a private, owner-readable file in the app’s no-backup directory. The file is not encrypted by this app. Only use this on a trusted TV. Anyone with authorized ADB access to this debug build can read the token. The app sends it to the GitHub API only, never to the release download redirect or PBS. Without a token, update checks stay offline.

To rotate the token, repeat setup and revoke the old token. To disconnect, run `bash tools/github-updates.sh disable` and [revoke the token on GitHub](https://github.com/settings/personal-access-tokens).

## Apply an update

After setup the app checks at launch at most once every 24 hours. The button lets you check immediately. Checks do not start playback or interrupt an episode. Select **Download** for a newer version, then **Install** once verification finishes. Android handles confirmation and any installation restrictions. If Android opens **Install unknown apps**, allow **PeaBeeEss Kids** only if you trust the APK, then press Back.

- If you return to the app, choose **Install** again.
- If Android returns to the TV launcher, reopen PeaBeeEss Kids and go back to **Settings**. If the button says **Check for updates**, check and download again. The permission stays enabled for this app.

Confirm **Install** or **Update** in the Android installer. Once installed, choose **Done** and reopen the app from the TV launcher. The installer’s **Open** button did not work on the Android TV 11 emulator. You can turn off the per-app permission afterward. If the TV blocks installation, you can use `adb install -r` with the verified APK instead.

## Prepare a compatible release

- Increment both `versionCode` and `versionName` in `app/build.gradle.kts`. Use numeric versions such as `1.1.1`. Run `./gradlew testDebugUnitTest assembleDebug`.
- Keep the package ID `dev.peabeeess.tv` and use the **same signing key** as the installed build. A fresh debug keystore on another computer or CI runner usually produces an incompatible signature. Preserve the existing key securely outside Git. Check the signing certificate with `apksigner verify --print-certs`.
- Publish a stable release on the private repository, mark it latest, and use the matching tag, for example `v1.1.1`. Attach exactly one universal APK up to 128 MiB. Keep tokens and playback files out of release assets.
- The app checks the download length, GitHub SHA-256 digest when supplied, package ID, version name, increasing version code and signing certificate. Drafts and prereleases are excluded. A failed check never launches the installer.
