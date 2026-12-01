# Spotify SDK

Drop the Spotify App Remote and Auth AARs here.

1. Download the latest release from https://github.com/spotify/android-sdk/releases
2. Unzip and copy `spotify-app-remote-release-*.aar` (and `spotify-auth-release-*.aar` if present) into this folder.
3. Sync Gradle. The wildcard `fileTree("libs", "*.aar")` in `app/build.gradle.kts` will pick them up.

The Spotify Android SDK is licensed under Apache 2.0 — do not commit the AAR to a public repo.
