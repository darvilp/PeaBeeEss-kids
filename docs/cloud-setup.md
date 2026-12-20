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

The first build needs Google Maven, Maven Central and the Gradle distribution. After dependency download, try `--offline`. The queue tests can also run with only the JDK using `./gradlew --configure-on-demand :queue:test`. Automated catalog tests use synthetic records. Local HLS clips and WebVTT are original fixtures, regenerable with `sh tools/fixtures.sh` and FFmpeg with libx264.

## TV smoke test

Install on an authorized Android TV device or emulator. Set `ANDROID_SERIAL` when more than one device is connected.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w dev.peabeeess.tv.test/androidx.test.runner.AndroidJUnitRunner
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n dev.peabeeess.tv/.MainActivity
```

The instrumentation APK is only needed to run the tests. The tests use their own databases and an isolated Compose activity. A synthetic program refresh simulates GraphQL success followed by an outage and checks the stored types and playback order.

1. Verify silent launch, focus visibility, Browse letter jumps and Search with the TV keyboard. Open a result, then press Back and verify the same card stays highlighted.
2. From Settings, choose Offline playback test. With autoplay on and All remaining selected, check both local clips, CC, pause, seek, Next and the final stop. Try canceling the countdown and turning autoplay off. The local clips do not require PBS.
3. Where permitted, search for an available pair of standard and ASL episodes. Check each filter, reopen the app, try the alternate edition shortcut in All videos and confirm that Next stays in the chosen edition.
4. Play a public full episode, try audio and captions, seek near the end and check the five-second countdown and transition. Press Home to check background pause. Verify resume and favorite persistence after relaunch. Interrupt connectivity to check Retry and Back.
5. Verify a hidden show disappears from the catalog, search and library. Check the full-episodes switch, optional PIN and watch-history confirmation. Restore the household settings when done.
6. On a physical TV, check launcher visibility, remote navigation, overscan, captions, hardware decoding, audio and A/V sync throughout two full episodes. Test a consented update with the same signer using [the updater guide](updates.md).

The client reads the public PBS KIDS home and program feeds, video pages and sitemaps. It can also request episode numbers and video types from `graph.services.pbskids.org`. The catalog remains usable if that host is unavailable. Playback requires current public availability in a supported region. Examples of hosts include `content.services.pbskids.org`, `pbskids.org`, `image.pbs.org`, `urs.pbs.org` and `kids.pbs-video.pbs.org`. No separate playback file is required.

## Cloud emulator observations

An Android TV API 25 x86 image ran on Emulator 37.3.10 without KVM. The default software CPU produced a SIGILL in the system H.264 decoder. This configuration worked with the existing TV AVD named PeaBeeTV25.

```sh
ANDROID_I_WANT_MY_TCG=yes emulator -avd PeaBeeTV25 -no-window -no-snapshot -no-audio \
  -gpu swiftshader -memory 2048 -accel off -cores 2 -feature -Wifi -qemu -cpu Nehalem
```

The cloud test used a temporary emulator system overlay for the environment proxy CA. No such CA ships in the APK. The emulator played both synthetic clips, sampled an API-listed video and a signed episode, displayed captions and advanced from one Sesame Street episode to the next after seeking near the end. Browse, search, filtering, resume and favorites were exercised through the TV interface. Software emulation was slow and sound was disabled. Physical hardware, full-length viewing and installation through Android's system updater still need testing.
