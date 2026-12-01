# Dzsipster – Android app

Kotlin + Jetpack Compose client for the Dzsipster server.

## Features

- QR scanning with CameraX and ML Kit
- Playback through the installed Spotify app (Spotify App Remote SDK)
- Round-based game: scan cards one by one, then reveal the whole round
- AR-style reveal: point the camera at the cards on the table and each one shows its year, artist and title over its QR code (ML Kit bounding boxes drawn on a Compose `Canvas`, no ARCore)
- Statistics screen with leaderboard and recent games

## Setup

1. **Spotify app registration** at https://developer.spotify.com/dashboard
   - Redirect URI: `hitsterclone://callback`
   - Add the SHA-1 of your debug keystore:
     ```bash
     keytool -list -v -keystore ~/.android/debug.keystore \
       -alias androiddebugkey -storepass android -keypass android | grep SHA1
     ```
   - Add your Spotify account as a test user.
2. **Configuration.** Do not edit `gradle.properties` in the repo. Put your values in your user-level Gradle file instead (`~/.gradle/gradle.properties`, on Windows `%USERPROFILE%\.gradle\gradle.properties`), which overrides the project file and stays out of Git:
   ```properties
   SPOTIFY_CLIENT_ID=<your client id>
   SERVER_BASE_URL=http://192.168.x.x:8080/
   ```
   For the emulator use `http://10.0.2.2:8080/`.
3. **Spotify SDK.** Download the App Remote AAR from https://github.com/spotify/android-sdk/releases into `app/libs/` (not redistributed here).
4. Open the `android/` folder in Android Studio, sync Gradle and run.

The phone needs the Spotify app with a Premium account; App Remote cannot play full tracks on the free tier.

## Code map

| File | Purpose |
| --- | --- |
| `HitsterApp.kt` | Application class, single Spotify connection |
| `MainActivity.kt` | Compose host, screen routing, round size (`roundTarget`) |
| `game/GameViewModel.kt` | Scan → resolve → play → reveal state machine |
| `scanner/QrAnalyzer.kt` | ML Kit barcode analyzer with debounce |
| `spotify/SpotifyController.kt` | App Remote wrapper |
| `data/HitsterApi.kt` | Retrofit API and repository |
| `data/StatsRepository.kt` | Game history and leaderboard |
| `ui/ScannerScreen.kt`, `ui/RevealScreen.kt`, `ui/ArRevealScreen.kt` | Camera, playing and AR reveal screens |
| `ui/StatsScreen.kt`, `ui/ScoringScreen.kt`, `ui/GameOverScreen.kt` | Scoring and statistics |

## Troubleshooting

- **Could not connect to Spotify:** Spotify app missing or logged out, or the dashboard config is wrong (redirect URI, SHA-1, test user).
- **Connects but nothing plays:** the account is not Premium.
- **Could not reach server:** wrong `SERVER_BASE_URL`, missing trailing slash, or a firewall blocks the port.
