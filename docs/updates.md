# Update a TV

On **Settings → About**, look for version 1.3.1. A TV with v1.3.0 installed should keep its favorites, playback history, progress, PIN and preferences during an upgrade. Avoid uninstalling or clearing storage.

## Update from Settings

Use **Settings → Check for updates → Download → Install**. If the app already found the update at launch, select **Download** directly. No GitHub sign-in is required for public releases. Android may show its per-app installation settings. If you trust this release, allow installation for PeaBeeEss Kids and return to Install. Some TVs return to the launcher. In that case reopen the app and repeat the check. Confirm the app name in Android’s installer.

## Install an APK manually

Download the universal APK from [Releases](https://github.com/darvilp/PeaBeeEss-kids/releases/latest). Use the TV’s package installer or connect ADB to your own TV and run the following commands. Select a specific TV with `ANDROID_SERIAL` if needed.

```sh
adb devices
adb install -r PeaBeeEss-Kids-TV-1.3.1.apk
```

Verify the version and your library on the TV. If Android reports incompatible signatures, stop and check the origin of the installed APK. A locally built debug APK may use a different certificate. Uninstalling erases household data.

## How access works

Since v1.3.0 the app asks GitHub for the latest stable release on launch at most once per day. A manual check works immediately. The first request is anonymous. When both the latest release and the list of releases return 404, the updater can retry with a credential carried over from a previous installation. It only sends credentials to the GitHub API. The release APK has no embedded credential or setup prompt.

**Remove private GitHub access** deletes the old credential on the TV. Revoke it separately in [GitHub settings](https://github.com/settings/personal-access-tokens). A successful anonymous check also removes a legacy credential from the TV. TVs without private access can update manually if the release requires sign-in. A TV still on v1.2.0 without a credential will need one manual upgrade.

## What gets installed

Only a newer stable GitHub release with one uploaded universal APK is eligible. Downloading requires a separate selection. The updater verifies the asset length, SHA-256 when supplied, package ID, version name, increasing build number and signing certificate. GitHub download redirects must use HTTPS and an approved asset host. Android performs the installation after confirmation. Branch commits, workflow artifacts, drafts and prereleases do not trigger updates.
