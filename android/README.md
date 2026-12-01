# Dzsipster — multi-card AR reveal update

This update adds round-based gameplay with AR overlay reveal. Drop these files into your existing project.

## File mapping

| From this zip | Goes into your project at |
|---|---|
| `app/src/main/java/com/example/hitsterclone/game/GameViewModel.kt` | replaces the existing one |
| `app/src/main/java/com/example/hitsterclone/MainActivity.kt` | replaces the existing one |
| `app/src/main/java/com/example/hitsterclone/ui/RevealScreen.kt` | replaces the existing one (now contains `PlayingScreen` composable — the in-round playing UI) |
| `app/src/main/java/com/example/hitsterclone/ui/ArRevealScreen.kt` | new file |
| `BUILD_GRADLE_PATCH.txt` | manual: add one dependency line to `app/build.gradle.kts` |

## Steps

1. Replace the four Kotlin files above.
2. Open `app/build.gradle.kts` and add this line in the `dependencies { }` block (near the other `camera-*` entries):

   ```kotlin
   implementation("androidx.camera:camera-mlkit-vision:1.3.4")
   ```

3. **Build → Clean Project**, then **Sync** Gradle, then **Run**.

## Gameplay

- Open the app → scan card 1 → song plays → players guess where it sits on the timeline
- Tap **Next card** → scan card 2 → and so on
- After scanning the 5th card, the button changes to **Reveal all 5 cards**
- Tap reveal → camera opens → point at the cards on the table → each one shows its year + artist + title floating over its QR
- Tap **Done** → round resets, next round begins

You can also reveal early with fewer than 5 cards via the small "Reveal early" link under the Next card button — useful for testing.

## How the AR works

The same ML Kit barcode scanner you've been using returns the bounding box of every QR code visible in each camera frame. `MlKitAnalyzer` (from `camera-mlkit-vision`) gives those boxes already mapped into the preview's own coordinate system, so we can overlay a Compose `Canvas` and just draw rectangles + text at those positions. No ARCore, no fancy tracking — it re-detects each frame, which makes overlays follow the cards smoothly as you move the camera.

Only cards from the current round get overlays. If you put down random other QR codes, they'll be silently ignored.

## Adjusting the round size

The round target is set in `MainActivity.kt`:

```kotlin
GameViewModel.Factory(
    repo = HitsterRepository(),
    spotify = app.spotify,
    roundTarget = 5,    // ← change this
)
```

Change to 3 for quicker rounds, 10 for longer ones, etc.
