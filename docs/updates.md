# Update a TV

On **Settings → About**, look for version 1.3.0. A TV with the project’s v1.2.0 installed should keep its favorites, playback history, progress, PIN and preferences during an upgrade. Avoid uninstalling or clearing storage.

## While releases are private

If the TV already has private access, use **Settings → Check for updates → Download → Install**. Android may show its per-app installation settings. If you trust this release, allow installation for PeaBeeEss Kids and return to Install. Some TVs return to the launcher. In that case reopen the app and repeat the check. Confirm the app name in Android’s installer.

For a new TV, expired access or a TV without a token, download the single APK from [Releases](https://github.com/darvilp/PeaBeeEss-kids/releases/latest) using a signed-in computer with repository access. Use the TV’s package installer or connect ADB to your own TV and run the following commands. Select a specific TV with `ANDROID_SERIAL` if needed.

```sh
adb devices
adb install -r PeaBeeEss-Kids-TV-1.3.0.apk
```

Verify the version and your library on the TV. If Android reports incompatible signatures, stop and check the origin of the installed APK. A locally built debug APK may use a different certificate. Uninstalling erases household data.

## How access works

v1.3.0 asks GitHub for the latest stable release on launch at most once per day. A manual check works immediately. The first request is anonymous. When both the latest release and the list of releases return 404, the updater can retry with a credential carried over from a previous installation. It only sends credentials to the GitHub API. The release APK has no embedded credential or setup prompt. The historical ADB provisioning helper requires a debuggable build and cannot provision v1.3.0.

**Remove private GitHub access** deletes the old credential on the TV. Revoke it separately in [GitHub settings](https://github.com/settings/personal-access-tokens). While the repository is private this leaves manual installation as the update method. Once releases are public, a successful anonymous check removes the old local credential automatically. A TV still on v1.2.0 without a credential will need one manual upgrade.

## What gets installed

Only a newer stable GitHub release with one uploaded universal APK is eligible. Downloading requires a separate selection. The updater verifies the asset length, SHA-256 when supplied, package ID, version name, increasing build number and signing certificate. GitHub download redirects must use HTTPS and an approved asset host. Android performs the installation after confirmation. Branch commits, workflow artifacts, drafts and prereleases do not trigger updates.
