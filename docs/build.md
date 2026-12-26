# Building and checking the TV client

## Environment

Use a full JDK 21, Android command-line tools, platform-tools, `platforms;android-36` and `build-tools;36.0.0`. SDK installation requires acceptance of the applicable Android SDK licenses. The checksum-pinned wrapper supplies Gradle 8.14.3. Set `JAVA_HOME` and `ANDROID_HOME` and put the JDK bin, SDK cmdline-tools/latest/bin, platform-tools and emulator directories on PATH. Provide writable Gradle and Android user directories. If the network requires a proxy, configure the JVM HTTPS proxy too.

See [signing and recovery](release.md) before preparing a release. Keep debug installations on a separate device or disposable emulator.

```sh
java -version
javac -version
sdkmanager --list_installed
adb version
adb devices
emulator -list-avds
./gradlew --version
./gradlew testDebugUnitTest testReleaseUnitTest assembleDebug assembleRelease
./gradlew assembleDebugAndroidTest lintDebug
```

The first build needs Google Maven, Maven Central and the Gradle distribution. After dependency download, try `--offline`. The queue tests can also run with only the JDK using `./gradlew --configure-on-demand :queue:test`. Automated catalog tests use synthetic records. Local HLS clips and WebVTT are original fixtures, regenerable with `sh tools/fixtures.sh` and FFmpeg with libx264.

The app's episode ordering and looping tests run with `testDebugUnitTest`. Android builds use the checked-in launcher artwork. To update the icon and TV banner after changing `tools/launcher.svg`, run `sh tools/launcher.sh` with Inkscape 1.x.

## TV smoke test

Install on an authorized Android TV device or emulator. Set `ANDROID_SERIAL` when more than one device is connected.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w dev.peabeeess.tv.test/androidx.test.runner.AndroidJUnitRunner
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n dev.peabeeess.tv/.MainActivity
```

The instrumentation APK is only needed to run the tests. The tests use their own databases and an isolated Compose activity. A synthetic program refresh simulates GraphQL success followed by an outage and checks the stored types and playback order. The filter test uses remote keys to change the saved edition and checks focus when the dialog reopens.

1. Verify silent launch, focus visibility, Browse letter jumps and Search with the TV keyboard. Open a result, then press Back and verify the same card stays highlighted.
2. On a debug build, choose Settings → Offline playback test. The release build omits this action and its media. With the default playback settings, verify Sunrise → Sunset → Sunrise, including both countdowns. Check CC, pause, seek and manual Next. Turn off Loop episodes and verify that Sunset has no Next and stops at the end. Check that a two-episode limit stops playback even with looping enabled. The local clips do not require PBS.
3. Open Browse, press Up to reach Filters and check all three choices. Check that Home shows the filter only when a restriction is active. Reopen the app to verify persistence. Where available, try the alternate edition shortcut in All videos and confirm that Next stays in the chosen edition.
4. Compare Season & episode with PBS order on a show where they differ. Play a public full episode, try audio and captions, seek near the end and check the five-second countdown and transition. Press Home to check background pause. Verify resume and favorite persistence after relaunch. Interrupt connectivity to check Retry and Back.
5. Verify a hidden show disappears from the catalog, search and library. Check the full-episodes switch, optional PIN and watch-history confirmation. Restore the household settings when done.
6. On a physical TV, check launcher visibility, remote navigation, overscan, captions, hardware decoding, audio and A/V sync throughout two full episodes. Test a consented update with the same signer using [the updater guide](updates.md).

The client reads the public PBS KIDS home and program feeds, video pages and sitemaps. It can also request episode numbers and video types from `graph.services.pbskids.org`. The catalog remains usable if that host is unavailable. Playback requires current public availability in a supported region. Examples of hosts include `content.services.pbskids.org`, `pbskids.org`, `image.pbs.org`, `urs.pbs.org` and `kids.pbs-video.pbs.org`.

## Upgrade test

1. Install a previous signed release on a disposable TV emulator. Save a favorite, pause partway through a video and turn off Autoplay.
2. Upgrade without uninstalling. Test both the [in-app updater](updates.md) and `adb install -r` on separate installations. Include one device below API 33 and one at API 33 or above to check signing compatibility.
3. Confirm the installed version and APK digest. Reopen from the TV launcher and verify the favorite, Resume action and Autoplay setting. A second check should report that the TV is up to date.

## Public updater smoke test

In Actions, run **Public TV upgrade** from main with the latest stable version (without the leading `v`) and its APK SHA-256 (without `sha256:`). The workflow installs v1.3.0 on fresh Android TV 11 and 14 emulators. It uses the app’s Settings screen and Android installer to upgrade, verifies the installed APK digest and confirms that Autoplay stays off after relaunch. No GitHub account or token is provisioned on either TV.
