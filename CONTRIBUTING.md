# Contributing

Test one TV interaction at a time. Include the remote steps, the expected result and what you actually saw. For playback changes, include the Android version, audio or subtitle selection and whether hardware decoding was tested. Share synthetic examples and cropped diagnostics free of viewing history or account information.

1. Use a short-lived branch and the [Android setup guide](docs/cloud-setup.md).
2. Keep automated tests independent of PBS. Use invented catalog entries and the original debug-only HLS clips. Avoid copying real thumbnails, media, signed URLs or response dumps.
3. Run `./gradlew testDebugUnitTest testReleaseUnitTest assembleDebug assembleDebugAndroidTest lintDebug assembleRelease`. Use a disposable TV emulator to verify focus, Back and any changed playback or update paths.
4. Explain changes to local data, permissions or network traffic in the pull request. Include migration tests for schema changes. Update the notices for new dependencies.

Use the D-pad as the primary input. Respect availability, licensing, access controls and provider backoff. Keep signing credentials and personal tokens outside Git. Report suspected vulnerabilities [privately](SECURITY.md).
