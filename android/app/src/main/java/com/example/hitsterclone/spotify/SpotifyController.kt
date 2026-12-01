package com.example.hitsterclone.spotify

import android.content.Context
import android.util.Log
import com.example.hitsterclone.BuildConfig
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.os.Handler
import android.os.Looper

sealed interface SpotifyState {
    data object Idle : SpotifyState
    data object Connecting : SpotifyState
    data object Connected : SpotifyState
    data class Error(val message: String) : SpotifyState
}

/**
 * Application-scoped wrapper around the Spotify App Remote SDK.
 *
 * Hold a single instance for the lifetime of the process so playback survives
 * configuration changes. The actual audio playback happens inside the user's
 * Spotify app — this object only sends control messages to it.
 */
class SpotifyController(private val appContext: Context) {

    private val _state = MutableStateFlow<SpotifyState>(SpotifyState.Idle)
    val state: StateFlow<SpotifyState> = _state.asStateFlow()

    @Volatile private var remote: SpotifyAppRemote? = null

    fun connect() {
        Log.i(TAG, "connect() called, state=${_state.value}, remote=${remote?.isConnected}")

        if (remote?.isConnected == true) {
            _state.value = SpotifyState.Connected
            return
        }
        if (_state.value is SpotifyState.Connecting) {
            Log.i(TAG, "Already connecting, skipping duplicate connect()")
            return
        }

        val clientId = BuildConfig.SPOTIFY_CLIENT_ID
        Log.i(TAG, "Client ID is ${if (clientId.isBlank()) "BLANK" else "${clientId.length} chars, starts with ${clientId.take(4)}"}")

        if (clientId.isBlank()) {
            _state.value = SpotifyState.Error(
                "SPOTIFY_CLIENT_ID is not set in gradle.properties"
            )
            return
        }

        // Check if Spotify is installed
        val spotifyInstalled = try {
            appContext.packageManager.getPackageInfo("com.spotify.music", 0)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Spotify app not found on device")
            false
        }
        Log.i(TAG, "Spotify installed: $spotifyInstalled")

        _state.value = SpotifyState.Connecting
        val params = ConnectionParams.Builder(clientId)
            .setRedirectUri("hitsterclone://callback")
            .showAuthView(true)
            .build()

        Log.i(TAG, "Calling SpotifyAppRemote.connect() with redirect=hitsterclone://callback")

        SpotifyAppRemote.connect(appContext, params, object : Connector.ConnectionListener {
            override fun onConnected(r: SpotifyAppRemote) {
                Log.i(TAG, "✓ Connected to Spotify App Remote")
                remote = r
                _state.value = SpotifyState.Connected
            }

            override fun onFailure(t: Throwable) {
                Log.w(TAG, "✗ Spotify App Remote connection failed: ${t.javaClass.simpleName}: ${t.message}", t)
                _state.value = SpotifyState.Error(
                    "${t.javaClass.simpleName}: ${t.message ?: "connection failed"}"
                )
                remote = null
            }
        })
        Handler(Looper.getMainLooper()).postDelayed({
            if (_state.value is SpotifyState.Connecting) {
                Log.w(TAG, "✗ Connection timed out after 15s — Spotify never responded")
                _state.value = SpotifyState.Error("Spotify connection timeout — check dashboard SHA-1 and package name")
                remote = null
            }
        }, 15_000)
    }

    fun play(uri: String) {
        val r = remote
        if (r == null || !r.isConnected) {
            Log.w(TAG, "play() called but not connected; reconnecting")
            connect()
            return
        }
        r.playerApi.play(uri).setErrorCallback { e ->
            Log.w(TAG, "play($uri) failed", e)
        }
    }

    fun pause() {
        remote?.playerApi?.pause()
    }

    fun resume() {
        remote?.playerApi?.resume()
    }

    fun disconnect() {
        remote?.let { SpotifyAppRemote.disconnect(it) }
        remote = null
        _state.value = SpotifyState.Idle
    }

    companion object {
        private const val TAG = "SpotifyController"
    }
}
