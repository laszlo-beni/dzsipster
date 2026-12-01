# Hitster Clone

A Hitster-style music guessing game: scan a QR card → a track plays on Spotify → guess where it slots on your timeline → tap Reveal to see the year.

## Repo layout

```
hitster-clone/
├── server/            Dockerized Express + SQLite API (card lookup)
├── card-generator/    Node script that turns your deck into printable QR cards
└── android/           Kotlin + Jetpack Compose app
```

## End-to-end setup

### 1. Run the server

```bash
cd server
cp .env.example .env
# Edit .env — set ADMIN_TOKEN to something secret

docker compose up -d --build
docker compose exec hitster-server node seed.js
curl http://localhost:8080/cards/a7k2p9
```

You should see the seeded Bohemian Rhapsody card. Server details in `server/README.md`.

### 2. Generate printable cards

```bash
cd ../card-generator
npm install
SERVER=http://localhost:8080 TOKEN=$(grep ADMIN_TOKEN ../server/.env | cut -d= -f2) \
  node generate.js
open out/cards.html       # macOS — or just double-click the file
```

Print double-sided, cut, done.

### 3. Set up Spotify

1. Create an app at https://developer.spotify.com/dashboard
2. Note the **Client ID**
3. Add redirect URI exactly: `hitsterclone://callback`
4. Add the SHA-1 of your debug keystore in "Users and Access":
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore \
     -alias androiddebugkey -storepass android -keypass android \
     | grep SHA1
   ```
5. Add any test accounts (your Spotify account) in "Users and Access"

### 4. Build the Android app

1. Open `android/` in Android Studio
2. Edit `android/gradle.properties`:
   ```
   SPOTIFY_CLIENT_ID=<your client id>
   SERVER_BASE_URL=http://10.0.2.2:8080/
   ```
   (`10.0.2.2` is the emulator's alias for your host machine. For a physical device, use your laptop's LAN IP.)
3. Download the Spotify AAR from https://github.com/spotify/android-sdk/releases and drop it in `android/app/libs/`
4. The user's device must have:
   - Spotify app installed
   - Spotify Premium (App Remote can't play full tracks on free)
5. Run

### 5. Play

- Open the app → grant camera permission
- App connects to Spotify (auth prompt the first time only)
- Point camera at a card → track plays
- Everyone guesses what year the song came out
- Tap **Reveal** to show the answer
- Tap **Scan next** for the next card

## Architecture

```
┌─────────┐  scan QR    ┌─────────────────┐  GET /cards/:id   ┌──────────┐
│ Card    │ ──────────▶ │ Android app     │ ────────────────▶ │ Server   │
│ (QR)    │             │ (CameraX +      │ ◀──────────────── │ (Docker) │
└─────────┘             │  ML Kit)        │  {spotify_uri,    └──────────┘
                        │                 │   year, artist,
                        │  play(uri)      │   title}
                        └────────┬────────┘
                                 │
                                 ▼ App Remote SDK
                        ┌─────────────────┐
                        │ Spotify app     │
                        │ (background     │
                        │  playback)      │
                        └─────────────────┘
```

## What's where

| File | Purpose |
|---|---|
| `server/index.js` | REST API: `GET /cards/:id`, admin upserts |
| `server/db.js` | SQLite schema (cards table) |
| `server/seed.js` | Sample deck (replace with your tracks) |
| `server/Dockerfile` | Multi-stage build, non-root user |
| `server/docker-compose.yml` | Persistent volume + healthcheck |
| `card-generator/generate.js` | Fetches deck, makes QR PNGs + printable HTML |
| `android/app/.../HitsterApp.kt` | Application class, single Spotify connection |
| `android/app/.../MainActivity.kt` | Compose host, screen routing |
| `android/app/.../scanner/QrAnalyzer.kt` | ML Kit barcode analyzer with debounce |
| `android/app/.../spotify/SpotifyController.kt` | App Remote wrapper |
| `android/app/.../game/GameViewModel.kt` | Scan → resolve → play state machine |
| `android/app/.../data/HitsterApi.kt` | Retrofit API + repository |
| `android/app/.../ui/ScannerScreen.kt` | CameraX preview |
| `android/app/.../ui/RevealScreen.kt` | Now-playing UI with Reveal/Scan next |

## Common issues

- **"Could not connect to Spotify"** — Spotify app not installed, not logged in, or your Spotify dashboard config is wrong (redirect URI, SHA-1, or the test account isn't whitelisted).
- **"Unknown card"** — The QR contents don't match any row in `cards`. Reseed or check the scanner is reading the right value.
- **App connects but playback never starts** — User is on free tier. Confirm Premium.
- **"Could not reach server"** — Emulator can't see `localhost` of your host. Use `10.0.2.2` instead. On a real device, use the LAN IP and make sure the laptop's firewall allows it.
- **Native sqlite build fails in Docker** — Rebuild with `docker compose build --no-cache`. The image installs python3/make/g++ in a build stage so this shouldn't recur.

## Going further

- Multiplayer: add `/games` endpoints that track turn order and timelines per session
- Region fallback: store ISRC + per-country URIs, pick by `Accept-Language`
- Difficulty mode: filter `cards` by decade or genre in the lookup endpoint
- HTTPS: put Caddy in front of the server with automatic certs

## License

MIT — do whatever you want, but don't ship "Hitster" as a product name (it's a trademark of Jumbo).
