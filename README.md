# ReTube

A YouTube app for Fire TV, made for the remote: no ads, SponsorBlock, up to 4K60 HDR, Google sign-in.

Two looks to switch between in **Settings → Theme**:
- **YouTube TV** (default): icon rail on the left, chips across the top.
- **Drift / Bolt**: pill tabs on top, a big featured video on Home.

## Install on the Fire TV

Every push to `main` builds an APK with GitHub Actions and publishes it as the latest release.

1. On the Fire TV, install **Downloader** from the Amazon Appstore and allow it to install unknown apps
   (Settings → My Fire TV → Developer options).
2. In Downloader, open
   `https://github.com/LordxHobo/ReTube/releases/latest/download/ReTube.apk` (only works while the repo is public).

Or from a computer with ADB (the Fire TV's IP is under Settings → My Fire TV → About → Network):

```
adb connect <fire-tv-ip>
adb install -r ReTube.apk
```

New builds install over the old one (same signing key), so you stay signed in.

## Remote

| Where | Button | Does |
|---|---|---|
| Player, controls hidden | OK | Play / pause |
| | ◀ ▶ | Back / forward 10 s |
| | ▲ ▼ | Show controls (▲ also undoes a SponsorBlock skip) |
| Player, controls shown | Back | Hide controls; Back again leaves |
| Shorts | ▲ ▼ | Previous / next Short |

## Under the hood

- Kotlin + Jetpack Compose, Media3 ExoPlayer.
- Signed-out browsing, search, channels and playback through [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor).
- Formats (including HDR) are requested directly and played as a generated DASH manifest.
- Signed-in feeds (Home, Subscriptions, History, Watch later) through YouTube's TV client.
- Sponsor skipping through the [SponsorBlock](https://sponsor.ajay.app) API.
