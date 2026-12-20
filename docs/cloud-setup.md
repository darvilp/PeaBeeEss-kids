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

Run the checked-in Gradle wrapper from the repository root.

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
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n dev.peabeeess.tv/.MainActivity
```

1. Verify silent launch. Move down to Sunset, then up to Sunrise. Press Select. Check picture, low tones, CC toggle, pause and seek. Press Back and confirm focus and in-session resume.
2. Let Sunrise end. Cancel the five-second countdown. Replay and let it complete. Sunset should play once with higher tones and return to the list. Check that Next skips immediately and is absent on Sunset.
3. Turn autoplay off. Confirm Sunrise stops without a countdown. Start Sunset directly and check that it cannot wrap. Press Home during playback and confirm audio stops.
4. On physical hardware, also check launcher visibility, remote focus, overscan, subtitle legibility, hardware decoding and A/V sync through the transition. A network failure and live PBS redirects need a separate permitted network source. The local demo cannot exercise them.

## Optional live smoke test (debug only)

Use only permitted, currently available, unencrypted public PBS KIDS streams in a supported region. Check the public pages for availability and DRM status first. Stop if access is denied. The app has no website parser. Its debug variant accepts a private file with two consecutive episodes of one show, in order. Keep this file outside the checkout. Each UTF-8 line has seven tab-separated fields without a header.

1. Episode ID
2. Title
3. Show
4. Season number
5. Episode number
6. Expiration time in Unix **milliseconds**
7. The original HTTPS HLS redirect supplied by PBS at urs.pbs.org (never a signed CDN URL)

Install the debug APK first. Run the following on an authorized device with the private file in your current directory.

```sh
adb shell am force-stop dev.peabeeess.tv
adb shell run-as dev.peabeeess.tv mkdir -p files
adb shell -T 'run-as dev.peabeeess.tv sh -c "cat > files/playback.tsv"' < playback.tsv
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n dev.peabeeess.tv/.MainActivity
```

Verify that the expected show replaces Bounce and that launch is silent. Press Select, enable English captions, seek near the end, verify the countdown and second stream, then check the final stop. Try Next separately. Interrupt connectivity and confirm that playback reports failure without restarting the queue. Invalid or expired input on launch falls back to Bounce. To restore the bundled demo, run `adb shell run-as dev.peabeeess.tv rm -f files/playback.tsv` and restart the app.

## Android TV emulator results

The debug APK ran on the Android TV API 25 x86 image with Emulator 37.3.10. The bundled clips played in order, showed captions and the cancellable countdown, then returned to the list with Finished and focus on Sunset. Two short, live PBS samples rendered captions and video. Remote checks covered pause, CC off/on, Forward, Next, Back, focus restoration and in-session resume.

The cloud VM lacked KVM. The default software CPU caused a decoder crash (SIGILL in the system H.264 decoder). The following configuration worked on that host with an existing TV AVD named PeaBeeTV25.

```sh
ANDROID_I_WANT_MY_TCG=yes emulator -avd PeaBeeTV25 -no-window -no-snapshot -no-audio \
  -gpu swiftshader -memory 2048 -accel off -cores 2 -feature -Wifi -qemu -cpu Nehalem
```

The live test also used the cloud proxy and its CA on a temporary emulator system image. The APK does not contain that CA. Software emulation was slow and logged audio underruns. Verify smooth playback, sound and A/V sync on a physical TV. Full PBS episodes and end-to-end transitions between live streams remain untested.
