# Building and checking the TV client

## Environment

Use a full JDK 21, Android command-line tools, platform-tools, `platforms;android-36` and `build-tools;36.0.0`. SDK installation requires acceptance of the applicable Android SDK licenses. The checksum-pinned wrapper supplies Gradle 8.14.3. Set `JAVA_HOME` and `ANDROID_HOME` and put the JDK bin, SDK cmdline-tools/latest/bin, platform-tools and emulator directories on PATH. Provide writable Gradle and Android user directories. If the network requires a proxy, configure the JVM HTTPS proxy too.

Verify the paths and installed packages in a fresh task. Files installed in task storage and a debug signing key are not guaranteed to persist. Preserve the original signing key securely outside Git for in-place upgrades.

```sh
java -version
javac -version
sdkmanager --list_installed
adb version
adb devices
emulator -list-avds
./gradlew --version
./gradlew testDebugUnitTest assembleDebug
./gradlew assembleDebugAndroidTest lintDebug
```

The first build needs Google Maven, Maven Central and the Gradle distribution. After dependency download, try `--offline`. The original proof-of-concept queue tests can also run with only the JDK using `./gradlew --configure-on-demand :queue:test`. Automated catalog tests use synthetic records. Local HLS clips and WebVTT are original fixtures, regenerable with `sh tools/fixtures.sh` and FFmpeg with libx264.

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
2. From Settings, choose Offline playback test. With the default playback settings, verify Sunrise → Sunset → Sunrise, including both countdowns. Check CC, pause, seek and manual Next. Turn off Loop episodes and verify that Sunset has no Next and stops at the end. Check that a two-episode limit stops playback even with looping enabled. The local clips do not require PBS.
3. Open Browse, press Up to reach Filters and check all three choices. Check that Home shows the filter only when a restriction is active. Reopen the app to verify persistence. Where available, try the alternate edition shortcut in All videos and confirm that Next stays in the chosen edition.
4. Compare Season & episode with PBS order on a show where they differ. Play a public full episode, try audio and captions, seek near the end and check the five-second countdown and transition. Press Home to check background pause. Verify resume and favorite persistence after relaunch. Interrupt connectivity to check Retry and Back.
5. Verify a hidden show disappears from the catalog, search and library. Check the full-episodes switch, optional PIN and watch-history confirmation. Restore the household settings when done.
6. On a physical TV, check launcher visibility, remote navigation, overscan, captions, hardware decoding, audio and A/V sync throughout two full episodes. Test a consented update with the same signer using [the updater guide](updates.md).

The client reads the public PBS KIDS home and program feeds, video pages and sitemaps. It can also request episode numbers and video types from `graph.services.pbskids.org`. The catalog remains usable if that host is unavailable. Playback requires current public availability in a supported region. Examples of hosts include `content.services.pbskids.org`, `pbskids.org`, `image.pbs.org`, `urs.pbs.org` and `kids.pbs-video.pbs.org`. No separate playback file is required.

## Cloud emulator observations

An Android TV API 25 x86 image ran on Emulator 37.3.10 without KVM. The default software CPU produced a SIGILL in the system H.264 decoder. This configuration worked with the existing TV AVD named PeaBeeTV25.

```sh
ANDROID_I_WANT_MY_TCG=yes emulator -avd PeaBeeTV25 -no-window -no-snapshot -no-audio \
  -gpu swiftshader -memory 2048 -accel off -cores 2 -feature -Wifi -qemu -cpu Nehalem
```

The cloud test used a temporary emulator system overlay for the environment proxy CA. No such CA ships in the APK. The emulator played both synthetic clips, sampled an API-listed video and a signed episode, displayed captions and advanced from one Sesame Street episode to the next after seeking near the end. Browse, search, filtering, resume and favorites were exercised through the TV interface. Software emulation was slow and sound was disabled. Physical hardware and full-length viewing still need testing.

## Private update check

In the [private emulator run](https://github.com/darvilp/PeaBeeEss-kids/actions/runs/50675850382) on Android TV API 30, the published v1.0.0 displayed setup instructions without a token and reported invalid access when given a deliberately invalid test credential through the ADB helper. A short-lived, read-only GitHub Actions token contained characters that the published client rejected locally.

The authenticated test used a v1.0.0 build from `0221a30` with only its allowed token characters extended to include dots and hyphens. It checked the real private release, downloaded and verified the APK, then opened Android’s per-app installation controls. Back returned to the launcher on this emulator. Reopening Settings and repeating Check, Download and Install brought up Android’s confirmation dialog. Android installed the published v1.1.0. Its installed SHA-256 matched the GitHub asset. After choosing Done and relaunching with the Leanback intent, the synthetic favorite, 12-second progress record and Autoplay preference survived. The published v1.1.0 rejected the same Actions token. The v1.1.1 review build accepted it and correctly found no newer stable release.

For a physical TV check, start with the unmodified v1.0.0, provision a fine-grained token using [the updater guide](updates.md), then check, download, install and reopen. Confirm the installed version, a saved favorite, playback progress and a second update check. The Actions test did not use a personal token.
