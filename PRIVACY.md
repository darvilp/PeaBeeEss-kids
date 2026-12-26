# Household privacy

PeaBeeEss Kids uses one shared library on the TV. Anyone with access to the app can see its shelves and history. There are no household accounts, analytics SDKs, ads added by the app or developer-operated servers.

## On the TV

- The app stores catalog metadata, favorite shows and videos, playback positions, history, hidden shows and playback preferences locally. A parent PIN is stored as a salted verifier. The PIN limits access to Settings and is intended for casual household use.
- Search runs against the local catalog. The app does not send typed queries to a search service. Your chosen TV keyboard may have its own network features.
- The app caches artwork and downloaded updates. It streams video without an offline video library. Android app backup is disabled in the manifest.
- A previous version may have stored a GitHub credential in the app’s private no-backup directory. It is not encrypted separately by the app. See [update controls](docs/updates.md).

## Network requests

The TV asks PBS services for catalog pages, artwork, metadata and streaming media. Requests can reveal which programs or videos you open. GitHub handles release checks and APK downloads. These services and their delivery providers can see ordinary connection information including the TV’s public IP address and requested resources. See [PBS KIDS privacy](https://pbskids.org/privacy/) and [GitHub privacy](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

## Clearing information

Use **Settings → Clear watch history and progress** twice to confirm. Favorites remain until you remove them on their detail pages. Remove inherited GitHub access in Settings and revoke the token on GitHub. Clearing app storage in Android settings or uninstalling the app erases the local library, preferences, PIN and cached data. There is no account-based recovery.
