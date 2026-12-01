# Dzsipster

A self-hosted, Hungarian take on the Hitster music guessing game. Scan a QR card, the song plays on Spotify, and players guess where it belongs on their timeline. After a round, point the camera at the cards on the table and the year, artist and title appear over each card.

> Unofficial fan project inspired by Hitster. Not affiliated with or endorsed by Jumbo; "Hitster" is their trademark. No original Hitster card data is included.

## Components

```
dzsipster/
├── server/            Node.js + Express + SQLite REST API, runs in Docker
├── card-generator/    Node scripts: import decks from Spotify, generate printable QR cards
└── android/           Kotlin + Jetpack Compose app (CameraX, ML Kit, Spotify App Remote)
```

| Area | What it does |
| --- | --- |
| Server | Card lookup, admin API (Bearer token), server-side Spotify OAuth (CSRF-protected `state`, automatic token refresh, client-credentials fallback), game history and leaderboard in SQLite |
| Card generator | Imports a deck (list of Spotify track links), enriches it with year/artist/title, renders printable double-sided A4 sheets |
| Android app | QR scanning with ML Kit, playback through the Spotify app, round-based game, AR-style reveal of all cards in the round, statistics screen |

## Architecture

```
┌─────────┐  scan QR   ┌──────────────────┐  GET /cards/:id    ┌─────────────────┐
│ Card    │ ─────────▶ │ Android app      │ ─────────────────▶ │ Server (Docker) │
│ (QR)    │            │ CameraX + ML Kit │ ◀───────────────── │ Express+SQLite  │
└─────────┘            │                  │  uri, year, artist └────────┬────────┘
                       │                  │  POST /games               │ Spotify Web API
                       └────────┬─────────┘  GET /stats/*              ▼ (OAuth)
                                │ App Remote SDK                ┌─────────────┐
                                ▼                               │ Spotify     │
                       ┌──────────────────┐                     └─────────────┘
                       │ Spotify app      │
                       └──────────────────┘
```

## Running it

### 1. Server

```bash
cd server
cp .env.example .env        # set ADMIN_TOKEN and the Spotify values
docker compose up -d --build
docker compose exec hitster-server node seed.js
curl http://localhost:8080/health
```

API overview:

| Endpoint | Auth | Purpose |
| --- | --- | --- |
| `GET /health` | – | Health check |
| `GET /cards/:id` | – | Look up a card by its QR id |
| `GET/POST/DELETE /admin/cards` | Bearer | Manage cards |
| `POST /admin/cards/enrich` | Bearer | Fill in year/artist/title from Spotify |
| `GET /admin/spotify/login` | Bearer | Start the Spotify OAuth flow |
| `POST /games`, `GET /games`, `GET /games/:id` | – | Save and list finished games |
| `GET /stats/leaderboard`, `GET /stats/summary` | – | Statistics for the app |

More in [`server/README.md`](server/README.md).

### 2. Cards

```bash
cd card-generator
npm install
export SERVER=http://localhost:8080 TOKEN=<your ADMIN_TOKEN>
node import.js deck-sajat.txt --out=out-sajat     # import a deck and render cards
```

Open `out-*/cards.html` in a browser and print double-sided (flip on long edge). More in [`card-generator/README.md`](card-generator/README.md).

### 3. Android app

See [`android/README.md`](android/README.md). Requires the Spotify app with a Premium account on the phone.

## Tech stack

Node.js 20, Express, better-sqlite3, Docker · Kotlin, Jetpack Compose, CameraX, ML Kit barcode scanning, Retrofit, Spotify App Remote SDK

## Roadmap

- [ ] Player avatars and sound effects
- [ ] Multi-phone sync for one game
- [ ] Container image built by GitHub Actions and deployed to my Kubernetes cluster

## License

MIT
