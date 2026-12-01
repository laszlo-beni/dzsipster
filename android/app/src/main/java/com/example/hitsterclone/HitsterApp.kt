// Add this single property to your existing HitsterApp class.
// Full file shown for clarity:

package com.example.hitsterclone

import android.app.Application
import com.example.hitsterclone.data.PlayerStore
import com.example.hitsterclone.data.SettingsStore
import com.example.hitsterclone.data.StatsRepository
import com.example.hitsterclone.spotify.SpotifyController

class HitsterApp : Application() {
    lateinit var spotify: SpotifyController
        private set
    lateinit var playerStore: PlayerStore
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var statsRepo: StatsRepository    // <-- NEW
        private set

    override fun onCreate() {
        super.onCreate()
        spotify = SpotifyController(this)
        playerStore = PlayerStore(this)
        settingsStore = SettingsStore(this)
        statsRepo = StatsRepository()          // <-- NEW (defaults to http://192.168.21.60:8086)
    }
}
