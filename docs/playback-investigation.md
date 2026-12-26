# Original PBS KIDS playback investigation

These notes describe the first prototype and the v1.1.2 playback fix. See the [current controls](../README.md#use-the-remote) for the release defaults, including looping and episode order.

**Recommendation — Build a small native playback prototype.** Four public episodes from three shows yielded playable audio, video and captions. The main maintenance risk is getting reliable episode data as PBS changes its website. No separate streaming server appears necessary for the samples.

## What worked

I inspected the public website without signing in. I followed the HLS links supplied by PBS and decoded one second of a low-bandwidth video rendition and its English audio with FFmpeg. I checked the first English subtitle segment for WebVTT. Each playlist had an end marker and each master playlist offered up to 1080p. The table reports the resolution actually decoded.

| Episode | Season / episode | H.264 video | Audio | Captions |
|---|---|---|---|---|
| [Sesame Street – Abby’s Beastie Bestie](https://pbskids.org/videos/watch/abbys-beastie-bestie/2820608) | 57 / 3 | 480 × 270 | AAC, 48 kHz | WebVTT |
| [Sesame Street – Elmo’s Game Night](https://pbskids.org/videos/watch/elmos-game-night/2820607) | 57 / 4 | 480 × 270 | AAC, 48 kHz | WebVTT |
| [Peg + Cat – The Flat Woman Problem / The Hanukkah Problem](https://pbskids.org/videos/watch/the-flat-woman-problem-the-hanukkah-problem/26339) | 1 / 36 | 640 × 360 | AAC, 48 kHz | WebVTT |
| [Weather Hunters – Through Rain, Sun, Snow or Hail](https://pbskids.org/videos/watch/through-rain-sun-snow-or-hail/2583972) | 1 / 21 | 640 × 360 | AAC, 48 kHz | WebVTT |

The four episode records indicated DRM was off. The streams tested had no HLS key tags. The manifests also advertised Spanish and English audio description. Track availability may vary. This was a short desktop decode test. Full-length playback, seeking, track changes, TV hardware decoding and transitions between episodes still need a device test. Live TV is outside this test.

## Playback returning to selection in v1.1.1

On Android TV, opening the featured *Weather Hunters* episode “Christmas in Africa” and selecting Play returned to the details page. The player was released before it prepared a stream. The app process stayed alive. PBS had supplied an HTTPS HLS redirect with path `/redirect/{id}/`. The resolver required the longer `/redirect/{id}/p/pbs-kids/` path even though PBS served a working playlist at the shorter address.

Version 1.1.2 accepts either path on `urs.pbs.org` for both program API records and watch pages. It sends the address as supplied. The existing checks for DRM, expiration and content identity still apply. A manually selected unavailable item stays on the player with Retry and Go back. Automatic advance still skips unavailable entries.

The same Details → Play sequence on the upgraded emulator showed moving video, captions and saved progress. Next started episode 27, “Corky’s Weird Rainforest Mystery”. Back returned to the original details page with Resume available. The unit tests use synthetic URLs so they do not depend on these episodes staying in rotation.

## Delivery and catalog

1. The [video homepage](https://pbskids.org/videos) and show pages embed structured JSON in the HTML. The show data includes show and video IDs, titles, descriptions, duration and video type. A search index can separate full episodes from shorts, music and clips. Store favorites by ID on the TV.
2. The episode page contains more detail. In the sample, `__NEXT_DATA__ → props.pageProps.videoData` held the video ID and optional expiry date. Its `mediaManagerAsset` included season and episode numbers, DRM status and video profiles. The show listings lacked episode numbers, so accurate sorting requires enriching those records. Cache details as shows are opened. Search coverage is limited to the indexed catalog.
3. PBS supplied playback URLs at `urs.pbs.org`. A redirect led to `kids.pbs-video.pbs.org` and an adaptive HLS master playlist. Media3 should receive the PBS-provided URL with explicit HLS MIME type because the starting URL can lack a file extension. Let the player follow ordinary HTTPS redirects and select the bitrate. Resolve fresh at playback time. Keep persistent bookmarks tied to episode IDs.
4. [Android Media3 ExoPlayer](https://developer.android.com/media/media3/exoplayer/hls) supports HLS, fragmented MP4 and WebVTT. Use the HLS module and set `MimeTypes.APPLICATION_M3U8`. Test the redirect and subtitle selection on the target TV before building out the interface.

## Why use our own queue

The [Sesame Street page](https://pbskids.org/videos/sesame-street) contained 30 full-episode entries representing 25 unique episode IDs. [Peg + Cat](https://pbskids.org/videos/peg-cat) had 79 entries for 73 unique episodes. [Weather Hunters](https://pbskids.org/videos/weather-hunters) had 31 for 26. Multiple collections can contain the same episode.

The two Sesame Street pages above both suggested [Tee Ball Trouble](https://pbskids.org/videos/watch/sesame-street-full-episodes/1385808/tee-ball-trouble/2825150), season 55 episode 35. The Weather Hunters page pointed to itself with autoplay disabled. These are website recommendations. They do not establish how the official Android TV app behaves.

A local ordering test used six distinct episode records, a duplicate and a clip. Filtering by show and type, deduplicating and sorting numerically put season 57 episode 4 immediately after episode 3. The test also confirmed that the queue ended after its last entry and excluded expired or already played entries.

**Suggested defaults**

- Open silently on favorites, continue watching and search. Moving focus never starts playback. Restore focus and scroll position on Back.
- After a deliberate Play action, build a finite list of available full episodes from the same show, starting at the selected episode. Offer a cancellable countdown, with repeat and shuffle off. Stop when the list ends.
- For missing numbering, use a labeled playlist order or leave those episodes available for manual selection. Refresh availability before playing. Skip unavailable items once and stop if none remain. Never restart the queue on error.
- Save resume positions locally. Keep watched history separate from the set already attempted in the current queue so a viewer can deliberately replay a favorite.

## Boundaries and next test

The [PBS KIDS terms](https://pbskids.org/privacy/termsofuse) limit the service to personal use and prohibit commercial exploitation. The [Google Play listing](https://play.google.com/store/apps/details?id=org.pbskids.video) restricts viewing to the US. I could not verify a supported third-party catalog API or permission to distribute a player. Public playback does not establish those rights. Respect availability, region and DRM restrictions. Confirm permissions with PBS before distributing the app.

For the first Android TV build, test two currently available consecutive episodes using Kotlin, Compose for TV and Media3. Verify silent launch, D-pad focus, Play, pause, seek, captions, Back, resume, canceling the countdown, one successful transition and a final stop. Also test an expired item and a network failure. If playback fails, show a clear explanation and offer to open PBS KIDS where supported.
