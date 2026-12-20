# Codex Cloud setup

Select this repository when creating a [Cloud environment](https://developers.openai.com/codex/environments/cloud-environments). The initial checkout contains documentation only, so automatic dependency detection may miss the Android toolchain.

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
