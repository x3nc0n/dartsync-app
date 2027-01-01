# DartSync for the web

The browser version of DartSync. It connects to the board over Web Bluetooth and works offline after the first load. For a native app, see [`../android`](../android).

| Games | Cricket | Player stats |
|---|---|---|
| ![Game picker](../docs/screenshots/home.png) | ![Cricket match](../docs/screenshots/cricket.png) | ![Player profile](../docs/screenshots/profile.png) |

The whole app, including sounds and fonts, is about 550 KB. Player data is typically well under 1 MB and lives in the browser's local storage. To share players and stats between boards, pair it with a [venue server](server/README.md) under **Settings → Venue server**.

Team mode is available from a game's setup screen: assign players to teams manually, share each team's game progress, and rotate the thrower among teammates. Team assignments are remembered with that game's last setup.

## Running it on the ThinkSmart

Use **Chrome** or another Chromium browser with Web Bluetooth, such as Brave. It is not available in Android WebView or Firefox, and it only works on `https://` pages or on `http://localhost`.

### Option A: serve it from the device (works with no network)

#### With the small server app

`android/webhost` wraps the built site in a little app, **DartSync Web**, that serves it on `http://127.0.0.1:8080` and opens it in Brave (or your default browser). It also starts after a reboot.

```bash
pnpm install && pnpm build          # in web/
./gradlew :webhost:assembleDebug    # in android/, Windows: .\gradlew.bat
adb install -r webhost/build/outputs/apk/debug/webhost-debug.apk
```

Open **DartSync Web** and tap **Start server and open scoreboard**. In the browser menu, **Add to Home screen** should open it without the address bar. After installing an update, reload twice. If Android reports a signature mismatch, uninstall the old server app first; player data is stored by the browser, not by the app.

#### With Termux

1. Build on a computer, in this folder: `pnpm install && pnpm build`.
2. Copy the `out` folder and `scripts/serve.mjs` to the device, keeping that layout (`dartsync/out`, `dartsync/scripts/serve.mjs`).
3. Install [Termux](https://termux.dev/), then run:

   ```bash
   pkg install nodejs
   node dartsync/scripts/serve.mjs
   ```

4. Open `http://localhost:8080` in Chrome, then choose **⋮ → Add to Home screen**.

After the first load the app is cached and opens without the server. Start the server again only to install an update, then reload twice.

### Option B: host it

Any static HTTPS host works. Open the address once on the device and add it to the home screen.

A plain `http://192.168.x.x` address from another machine will load but cannot connect to the board unless you add that origin to `chrome://flags/#unsafely-treat-insecure-origin-as-secure`.

### First connection

1. Turn on Bluetooth and allow Chrome the *Nearby devices* (or *Location* on older Android) permission.
2. Power the board and tap **Connect board**.

The app reconnects by itself if the link drops. To also reconnect after Chrome restarts without the device picker, enable `chrome://flags/#enable-web-bluetooth-new-permissions-backend`.

### Kiosk tips

- In Android settings, turn off battery optimisation for Chrome and set the screen timeout to suit you.
- Export a backup from **Settings** now and then. Clearing Chrome's site data erases all profiles.

## Development

Requires Node 22.13+ and pnpm 10. Run these in `web/`:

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
server         optional venue server and dashboard (see server/README.md)
```

To add a game, implement `GameDef` (see `src/core/types.ts`), add it to `src/core/games/index.ts` and give it an icon in `src/ui/icons.tsx`.
