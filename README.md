# PeaBeeEss-kids

An unofficial, personal PBS KIDS video client planned for **Android TV and Google TV**. Open the app in silence, find a show with the remote, and decide what plays next.

**Status** — The debug APK has been built and tested on an Android TV API 25 emulator. A physical TV test is still pending. The demo plays two original 16-second HLS clips with English WebVTT captions from local assets. The bundled demo works offline. An optional debug-only device test accepts two public PBS HLS redirects from a private file. See [build and device checks](docs/cloud-setup.md) and the separate [desktop playback investigation](docs/playback-investigation.md).

## GitHub updates

On the TV, select **Check for updates** below Autoplay. [Set up read-only access](docs/updates.md) once for this private repository. The app then checks on launch at most once every 24 hours. Download and installation both require your input.

## Demo checklist

1. Launch without previews or audio. Use the D-pad to select an episode and press Play.
2. Check pause, seeking, captions, resume and Back. Returning to the list should restore focus to the selected episode.
3. With autoplay enabled, show a cancellable countdown and play the next available episode once. Stop at the end. With autoplay disabled, stop after the selected episode.
4. Verify that an expired episode or failed connection cannot cause a retry loop.

## Planned browsing and playback features

- Search by show or episode title. Save favorite shows, favorite episodes and viewing progress on the device.
- Keep clips separate from full episodes. Deduplicate by episode ID across collections and sort known season and episode numbers numerically.
- Keep autoplay within the selected show. Let viewers skip watched episodes, set an episode limit and replay a favorite intentionally.
- Resolve playback URLs when needed. Keep website parsing separate from catalog, queue and player code so a change to the PBS website is easier to fix.

## Phones and tablets

Share the catalog, queue, playback and persistence logic. Keep touch controls and adaptive layouts possible while prioritizing remote navigation and readable TV layouts. A separate mobile app is outside the first milestone.

## Development

See the [Codex Cloud setup notes](docs/cloud-setup.md) for toolchain preparation and the first build checks.

This project is independent of PBS. Respect the [PBS KIDS terms](https://pbskids.org/privacy/termsofuse), US viewing restrictions and content availability. The repository contains no PBS media.
