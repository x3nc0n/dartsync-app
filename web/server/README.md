# DartSync venue server

An optional self-hosted backend for places with more than one board, such as a pub, club or league. It shares players, stats and match history between boards and gives you a dashboard for managing them.

Boards don't depend on it. They keep scoring when it's unreachable and send their results later.

## What you get

- **Dashboard** at `/admin/`: live matches on each board, a leaderboard for all time, 30 days or 7 days, player profiles with heatmaps, recent games, and backup, restore and reset.
- **Stats:** 01 average per three darts (PPR) and per dart (PPD), Count Up points per game (PPG), Cricket marks per round, checkouts, 180s and more.
- **Player management:** add, rename, delete, and merge duplicates.
- **The web app** at `/`, served by the same container.

## Run it with Docker

In the repository root, create a `.env` file:

```ini
ADMIN_PASSWORD=choose-a-long-one
VENUE_NAME=The Test Arms
TZ=Europe/London
```

Then:

```bash
docker compose up -d --build
```

The dashboard is at `http://<computer>:8080/admin/`. Allow the port through the computer's firewall so that boards can reach it.

| Variable | Default | Meaning |
|---|---|---|
| `ADMIN_PASSWORD` | required | Dashboard password |
| `VENUE_NAME` | `DartSync venue` | Shown on the dashboard |
| `VENUE_PORT` | `8080` | Port on the host (Compose only) |
| `TZ` | `UTC` | Decides when "games today" starts |

## Without Docker

Node 22.13 or newer, in `web/`:

```bash
pnpm install && pnpm build && pnpm build:server
ADMIN_PASSWORD=choose-a-long-one pnpm start:server
```

Data goes in `data/` (set `DATA_DIR` to change it), and `PORT` changes the port. On Windows PowerShell, set `$env:ADMIN_PASSWORD` first.

## Pair a board

1. On the dashboard, open **Boards** and get a pairing code. It works once, for 10 minutes.
2. On the board, open **Settings → Venue server** and enter the server's address (for example `192.168.1.20:8080`), the code and a name for the board.

Both the Android app and the web app pair this way. On pairing, the board uploads its players and history, then uses the venue's copy. Unpairing keeps a copy on the board.

## HTTPS and Bluetooth

The **Android app** connects to the board over Bluetooth whether the server uses HTTP or HTTPS.

Browsers only allow Bluetooth on `https://` pages or `localhost`. If boards use the **web app served by this server**, turn on the included HTTPS proxy:

```bash
VENUE_HOST=192.168.1.20 docker compose --profile https up -d
```

It uses its own certificate authority, so each device must install and trust the root certificate:

```bash
docker compose cp https:/data/caddy/pki/authorities/local/root.crt .
```

A web app served from somewhere else over HTTPS can only sync with a server that is also HTTPS.

## Security

The server is meant for your own network. Don't expose it to the internet without HTTPS in front of it.

- Each board gets its own token, which you can revoke under **Boards**.
- Failed passwords and pairing codes are rate limited.
- Over plain HTTP, the password and tokens can be read by others on the same network.

## Data and backups

Everything is in one SQLite database, `venue.db`, in the `venue-data` volume. To copy it, stop the server first:

```bash
docker compose stop venue
docker compose cp venue:/data ./venue-backup
docker compose start venue
```

**Export backup** on the dashboard saves players and the most recent games in the same format the boards use.

## How stats are counted

A player's lifetime stats are what they had when first uploaded, plus every finished match the server receives. A match is counted once however often it's sent. Games a board played while unpaired appear in the history when it pairs again, but don't add to the stats of players the server already knows.
