# Security

Use the [private vulnerability reporting form](https://github.com/darvilp/PeaBeeEss-kids/security/advisories/new) if available. Otherwise contact the repository owner privately through an existing trusted channel. Do not put sensitive details in a public issue. Include the app and Android versions, a minimal reproduction using test data and the impact.

Never send a child’s viewing history, PIN, access token, keystore, signed streaming URL or an unedited device log. Revoke exposed credentials at their source. A missing signing key can prevent future updates.

Use the latest [signed release](https://github.com/darvilp/PeaBeeEss-kids/releases/latest) for household viewing. Earlier debug packages allowed authorized ADB clients to read app data. Disable debugging after setup. Review [update checks](docs/updates.md) and [signing identities](docs/release.md) before installing an APK from another location.
