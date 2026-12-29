# DartSync

An offline scoreboard for [Granboard](https://www.gran-darts.com/) electronic dartboards, built to run on a wall-mounted Lenovo ThinkSmart running LineageOS. It connects over Web Bluetooth, keeps everything on the device and needs no account or internet.

Forked from [bastiennoel93/granboard-app](https://github.com/bastiennoel93/granboard-app) and rebuilt; the Granboard protocol mapping and sounds come from that project.

| Games | Cricket | Player stats |
|---|---|---|
| ![Game picker](docs/screenshots/home.png) | ![Cricket match](docs/screenshots/cricket.png) | ![Player profile](docs/screenshots/profile.png) |

## Features

- **10 games:** 01 (301/501/701, double in, double or master out, checkout hints), Cricket (standard and cut-throat), Count Up, Gotcha, Killer, Shanghai, Baseball, Halve It, Round the Clock and Bob's 27
- **1–8 players**, guests, and three computer opponents
- **Profiles** with win rate, 01 average, MPR, best checkout, 100+/140+/180 counts, streaks and a heatmap of where darts land
- **Leaderboard and history** of the last 300 games (lifetime stats are kept after games drop off)
- Undo, resume after a restart, on-screen board for scoring by tap, sounds, optional spoken caller, screen kept awake during a game
- Backup and restore to a JSON file

The whole app, including sounds and fonts, is about 550 KB. Player data is typically well under 1 MB and lives in the browser's local storage.

## Running it on the ThinkSmart

Use **Chrome**. Web Bluetooth is not available in Android WebView or Firefox, and it only works on `https://` pages or on `http://localhost`.

### Option A: serve it from the device (works with no network)

1. Build on a computer: `pnpm install && pnpm build`.
2. Copy the `out` folder and `scripts/serve.mjs` to the device, keeping that layout (`dartsync/out`, `dartsync/scripts/serve.mjs`).
3. Install [Termux](https://termux.dev/), then run:

   ```bash
   pkg install nodejs
   node dartsync/scripts/serve.mjs
   ```

4. Open `http://localhost:8080` in Chrome, then choose **⋮ → Add to Home screen**.

After the first load the app is cached and opens without the server. Start the server again only to install an update, then reload twice.

### Option B: host it

Any static HTTPS host works; the included workflow deploys to Azure Static Web Apps. Open the address once on the device and add it to the home screen.

A plain `http://192.168.x.x` address from another machine will load but cannot connect to the board unless you add that origin to `chrome://flags/#unsafely-treat-insecure-origin-as-secure`.

### First connection

1. Turn on Bluetooth and allow Chrome the *Nearby devices* (or *Location* on older Android) permission.
2. Power the board and tap **Connect board**.

The app reconnects by itself if the link drops. To also reconnect after Chrome restarts without the device picker, enable `chrome://flags/#enable-web-bluetooth-new-permissions-backend`.

### Kiosk tips

- In Android settings, turn off battery optimisation for Chrome and set the screen timeout to suit you.
- Export a backup from **Settings** now and then. Clearing Chrome's site data erases all profiles.

## Development

Requires Node 22+ and pnpm 10.

```bash
pnpm dev         # dev server
pnpm test        # game engine and storage tests
pnpm lint
pnpm build       # type check and build into out/
pnpm serve       # serve out/ on http://localhost:8080
pnpm test:e2e    # browser tests at 1280×800 and 960×600 (build first)
```

```
src/core       game rules, no UI. A match is a list of events replayed from the start,
               so undo and resume are trivial.
src/services   Bluetooth link, local storage, sound
src/ui         Preact screens and the SVG dartboard
scripts        static server and offline service worker template
```

To add a game, implement `GameDef` (see `src/core/types.ts`), add it to `src/core/games/index.ts` and give it an icon in `src/ui/icons.tsx`.

## License

[MIT](LICENSE)
