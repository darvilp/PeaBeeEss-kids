# Codex Cloud setup

Select this repository when creating a [Cloud environment](https://developers.openai.com/codex/environments/cloud-environments). Verify the Android tools in a fresh task even if a previous session built successfully.

## Setup prompt

> Prepare this environment for native Android development with Kotlin, Compose for TV and AndroidX Media3. Android TV is the primary target. Keep phones and tablets in scope for later touch layouts. Install a compatible JDK, Android SDK command-line tools, platform-tools, a stable Android SDK platform and matching build tools. Set JAVA_HOME, ANDROID_HOME and PATH for future tasks. Verify java, javac, sdkmanager and adb, and report installed versions and the SDK path. Check access to Google Maven, Maven Central and Gradle distributions. Leave application scaffolding for the first development task.

## Verification

Run these checks after setup and again in a new task to confirm that the tools persisted.

```sh
java -version
javac -version
sdkmanager --list_installed
adb version
```

Once the Android project exists, commit its Gradle wrapper and run the following from the repository root.

```sh
./gradlew testDebugUnitTest assembleDebug
```

Use synthetic records for offline tests of ordering, duplicates, expiry and queue termination. Test real playback on a TV or TV emulator with a remote. The initial investigation observed requests to `pbskids.org`, `urs.pbs.org` and `kids.pbs-video.pbs.org`. The build and offline unit tests should work independently of PBS availability.

## Prototype build

Use a full JDK 21, Android command-line tools, platform-tools, `platforms;android-36` and `build-tools;36.0.0`. The environment owner must review and accept the applicable SDK licenses before installation. Set `JAVA_HOME` and `ANDROID_HOME` and add their bin, cmdline-tools/latest/bin and platform-tools directories to PATH. Provide writable Gradle and Android user directories. If the network requires a proxy, configure the JVM HTTPS proxy too. The checksum-pinned wrapper supplies Gradle 8.14.3.

From the repository root, run the wrapper command above. The queue tests can also run with just the JDK. After the first dependency download, add `--offline`.

```sh
./gradlew --configure-on-demand :queue:test
```

The checked-in HLS and WebVTT assets are synthetic. Regenerate with `sh tools/fixtures.sh` using FFmpeg with libx264. No PBS URLs or network permissions are needed for the demo.

## TV smoke test

On a TV emulator or an already authorized physical TV, install the debug build and launch the Leanback activity.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.peabeeess.tv/.MainActivity
```

1. Verify silent launch. Move down to Sunset, then up to Sunrise. Press Select. Check picture, low tones, CC toggle, pause and seek. Press Back and confirm focus and in-session resume.
2. Let Sunrise end. Cancel the five-second countdown. Replay and let it complete. Sunset should play once with higher tones and return to the list. Check that Next skips immediately and is absent on Sunset.
3. Turn autoplay off. Confirm Sunrise stops without a countdown. Start Sunset directly and check that it cannot wrap. Press Home during playback and confirm audio stops.
4. On physical hardware, also check launcher visibility, remote focus, overscan, subtitle legibility, hardware decoding and A/V sync through the transition. A network failure and live PBS redirects need a separate permitted network source. The local demo cannot exercise them.
