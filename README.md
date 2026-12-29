# DartSync

A scoreboard and game console for [Granboard](https://gran-darts.com/) electronic dartboards, designed for a wall-mounted touch screen such as a Lenovo ThinkSmart running LineageOS. No account, no cloud, no ads.

| Game picker | Cricket | 01 |
|---|---|---|
| ![Game picker](fastlane/metadata/android/en-US/images/phoneScreenshots/1.png) | ![Cricket match](fastlane/metadata/android/en-US/images/phoneScreenshots/2.png) | ![01 match](fastlane/metadata/android/en-US/images/phoneScreenshots/3.png) |

- **10 games:** 01, Cricket, Count Up, Gotcha, Killer, Shanghai, Baseball, Halve It, Round the Clock and Bob's 27.
- **1 to 8 players:** saved profiles, guests and three computer opponents.
- **Tracking:** averages, marks per round, hit heatmaps, leaderboard, the last 300 games, backup and restore.
- **Small:** everything is stored on the device. You can also score by tapping the on-screen board.
- **Venues:** an optional self-hosted [server](web/server/README.md) shares players and stats between boards, with a management dashboard.

## What is in this repository

| Folder | What it is |
|---|---|
| [`android/`](android) | Native Android app (Kotlin, Jetpack Compose), plus a small app that serves the web version on the device. |
| [`web/`](web) | Browser app (TypeScript, Preact) that uses Web Bluetooth. |
| [`web/server/`](web/server) | Venue server and dashboard, also packaged as a container ([`compose.yaml`](compose.yaml)). |
| [`fastlane/`](fastlane) | Store listing text and images, read by F-Droid. |
| [`fdroid/`](fdroid) | Draft F-Droid build recipe. |

## Ways to run it

| Setup | Players and stats live | Needs a network |
|---|---|---|
| Android app | On the device | No |
| Web app, served on the device or from static hosting | In the browser | Only to load it |
| Either of these paired with a venue server | On the server, with a copy on each board | To sync; games still work without it |

Both apps have the same games and features. Unpaired, they store their data separately.

## Status

The apps and server are tested with unit and browser tests. The Android app runs on a ThinkSmart View. **The web app's Bluetooth hasn't been tested with a real board.**

## Credits and AI disclosure

Forked from [bastiennoel93/granboard-app](https://github.com/bastiennoel93/granboard-app), which worked out the Granboard Bluetooth protocol used here. The rebuild, including both apps and this documentation, was written by an AI coding agent (GitHub Copilot) under human direction.

This project is not affiliated with or endorsed by the makers of Granboard.

## Licence

[MIT](LICENSE). The Android app bundles the Barlow Condensed font under the [SIL Open Font License](android/licenses/BarlowCondensed-OFL.txt).
