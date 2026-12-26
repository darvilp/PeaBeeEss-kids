<img src="app/src/main/res/drawable-xxxhdpi/banner.png" alt="PeaBeeEss Kids TV" width="320">

# PeaBeeEss Kids

An independent, on-demand PBS KIDS player for Android TV and Google TV. Find a show with the remote, choose an episode or ASL edition, and pick up where your household left off. Playback starts only when you choose Play or Resume.

[Download the latest APK](https://github.com/darvilp/PeaBeeEss-kids/releases/latest) · [Update a TV](docs/updates.md) · [Privacy](PRIVACY.md) · [Build and test](docs/cloud-setup.md)

| Playback settings | Five-second countdown |
| --- | --- |
| ![TV controls for episode order, looping, ASL and captions](docs/images/settings.png) | ![Cancel or play the next item in the synthetic debug playlist](docs/images/countdown.png) |

## Install

Use the signed universal APK on Android TV 6.0 or later. While the repository is private, sign in on a computer with repository access to download it. Open the APK with the TV’s installer or use ADB on a trusted connection. To upgrade, install over the existing app.

```sh
adb install -r PeaBeeEss-Kids-TV-1.3.0.apk
```

Version 1.3.0 is a non-debuggable release. TVs with existing private access can use **Settings → Check for updates**. New installations can check public releases without signing in once those are available. No credentials are bundled in the APK.

## Use the remote

- **Home** has a featured video, Continue Watching, Next Up, favorites, shows, recent episodes, movies and an American Sign Language shelf when available. Select a video to start it or inspect its details.
- **Browse** has an A–Z jump bar. Select a show to see episodes, seasons when known and separate groups for podcasts and short videos. **Search** uses the TV keyboard and matches show names and video title prefixes. Press Left at the start of a row to open navigation. Back returns to the previous view.
- **Filters** on Browse, Search and show pages let you choose **All videos**, **ASL only** or **Hide ASL** for this TV. Home shows a filter button only while a filter is active. You can also cycle through the options in **Settings → ASL filter**. With All videos selected, a matching alternate edition has a shortcut on the video details page. A yellow badge identifies signed videos. Captions are separate.
- **My Library** holds favorite shows and videos, unfinished videos and watch history. Resume, start over or mark a video watched from its details.
- **Playback** uses Select to play or pause. Press Up and then Left or Right on the timeline to jump by minutes. The control bar has shorter seeks, caption and audio preferences, Next when available, and Stop. Language and audio description availability depends on the stream.
- **Settings → Playback → Episode order** defaults to season and episode number. Episodes missing either number follow in PBS order. Choose **PBS order** to follow the program listing throughout. The show's episode list, Next, autoplay and Home's Next Up use this choice.
- **Loop episodes** is on by default. After the last full episode, Next and autoplay return to the first available episode of the same show and edition. A single episode repeats. Turn looping off to stop at the last episode. Movies, podcasts and clips play individually.
- **Autoplay** offers five seconds to cancel or play now. Turn it off to advance only by pressing Next. **Episodes per session** can limit playback to one, two or three episodes, including the selected episode and any repeats.
- **Settings** lets parents hide shows, require full episodes and protect Settings with a four-digit PIN. Clearing history leaves favorites intact.

## Catalog and availability

The app reads the [public PBS KIDS home API](https://content.services.pbskids.org/v2/kidspbsorg/home/?imgsizes=showLogo:88x88,showLogoSquare:100x100) and its program listings. The [video pages](https://pbskids.org/videos) add artwork, more listings, ASL collections, numbering and playback metadata. Public video sitemaps fill search gaps in the background. Each source may change or omit information. The TV caches metadata and search results get more complete as indexing proceeds. The indexer waits between requests and pauses between shows or sitemap pages during playback or while off screen. The home catalog can be reused for six hours and completed program and sitemap refreshes for a day. Reopen the app to continue, or use Settings → Refresh catalog.

The app also asks [PBS KIDS GraphQL](https://graph.services.pbskids.org/graphql) for missing season and episode numbers and checks the exact type of episodes listed only by the program API. It matches records by PBS media ID. Podcasts and shorts stay out of episode autoplay when identified. A failed or incomplete lookup leaves the existing program feed, website data and previously cached metadata available. On a first visit during an outage, some titles can still have the broader episode label supplied by PBS. Try **Settings → Refresh catalog** after service recovers.

A sitemap entry with no show or episode classification is withheld when a show is hidden or full-episodes-only is enabled. ASL detection uses PBS title labels. Pairing requires a unique opposite edition with matching show, type, title and compatible episode numbers. Availability is checked again at Play. The player uses clear PBS HLS redirects and leaves playback restrictions in place. No PBS video is bundled or rehosted.

## Development and roadmap

Built with Kotlin, Compose for TV, Media3, Room and DataStore. Start with [building and TV checks](docs/cloud-setup.md), [contributing](CONTRIBUTING.md) or [the playback investigation](docs/playback-investigation.md). Maintainers can review [release signing](docs/release.md) and [security reporting](SECURITY.md).

Next priorities are physical TV coverage across Android versions, hardware playback and caption checks, and a full update test with anonymous release downloads when available.

## License and independence

Project code is under [Apache 2.0](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md). PeaBeeEss Kids is independent of PBS and is not endorsed by PBS. The project license covers no PBS media, marks or distribution rights. Respect the [PBS KIDS terms](https://pbskids.org/privacy/termsofuse), US viewing restrictions and content availability.
