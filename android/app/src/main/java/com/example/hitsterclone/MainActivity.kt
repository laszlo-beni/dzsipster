package com.example.hitsterclone

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hitsterclone.data.HitsterRepository
import com.example.hitsterclone.game.GameState
import com.example.hitsterclone.game.GameViewModel
import com.example.hitsterclone.spotify.SpotifyState
import com.example.hitsterclone.ui.ArRevealScreen
import com.example.hitsterclone.ui.GameOverScreen
import com.example.hitsterclone.ui.HomeScreen
import com.example.hitsterclone.ui.PlayingScreen
import com.example.hitsterclone.ui.ScannerScreen
import com.example.hitsterclone.ui.ScoringScreen
import com.example.hitsterclone.ui.StatsScreen
import com.example.hitsterclone.ui.theme.HitsterTheme
import com.spotify.sdk.android.auth.AuthorizationClient
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels {
        val app = application as HitsterApp
        GameViewModel.Factory(
            repo = HitsterRepository(),
            spotify = app.spotify,
            playerStore = app.playerStore,
            settingsStore = app.settingsStore,
            statsRepo = app.statsRepo,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HitsterTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val spotifyState by viewModel.spotifyState.collectAsStateWithLifecycle()
                    val players by viewModel.players.collectAsStateWithLifecycle()
                    val currentRound by viewModel.currentRound.collectAsStateWithLifecycle()
                    val winTarget by viewModel.winTarget.collectAsStateWithLifecycle()
                    val cardsPerPlayer by viewModel.cardsPerPlayer.collectAsStateWithLifecycle()
                    val currentlyPlayingCardId by viewModel.currentPlayingCardId.collectAsStateWithLifecycle()
                    val showingStats by viewModel.showingStats.collectAsStateWithLifecycle()

                    val nextPlayer = remember(players, currentRound) {
                        if (players.isEmpty()) null
                        else players[currentRound.size % players.size]
                    }

                    val haptic = LocalHapticFeedback.current
                    var flashAlpha by remember { mutableFloatStateOf(0f) }
                    LaunchedEffect(Unit) {
                        viewModel.scanEvents.collect {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            animate(
                                initialValue = 0.45f,
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 380),
                            ) { value, _ -> flashAlpha = value }
                        }
                    }

                    Box(Modifier.fillMaxSize()) {
                        if (showingStats) {
                            StatsScreen(
                                statsRepo = (application as HitsterApp).statsRepo,
                                players = players,
                                onBack = viewModel::hideStats,
                            )
                        } else {
                            when (val s = state) {
                                is GameState.Home -> HomeScreen(
                                    players = players,
                                    winTarget = winTarget,
                                    cardsPerPlayer = cardsPerPlayer,
                                    onStartGame = viewModel::startGame,
                                    onAddPlayer = viewModel::addPlayer,
                                    onRemovePlayer = viewModel::removePlayer,
                                    onResetScores = viewModel::resetScores,
                                    onSetWinTarget = viewModel::setWinTarget,
                                    onSetCardsPerPlayer = viewModel::setCardsPerPlayer,
                                    onOpenStats = viewModel::showStats,
                                )
                                is GameState.Scanning -> ScannerScreen(
                                    onScanned = viewModel::onScanned,
                                    nextPlayer = nextPlayer,
                                )
                                is GameState.Loading -> LoadingScreen()
                                is GameState.Playing -> PlayingScreen(
                                    entries = s.entries,
                                    roundTarget = s.roundTarget,
                                    paused = s.paused,
                                    currentPlayer = s.current.player,
                                    onTogglePause = viewModel::togglePause,
                                    onReplay = viewModel::replayCurrent,
                                    onNextCard = viewModel::nextCard,
                                    onRevealAll = viewModel::revealAll,
                                )
                                is GameState.ArReveal -> ArRevealScreen(
                                    entries = s.entries,
                                    currentlyPlayingCardId = currentlyPlayingCardId,
                                    onPlayCard = viewModel::playCard,
                                    onApply = viewModel::applyArVerdicts,
                                    onManualScoring = viewModel::goToScoring,
                                    onExit = viewModel::skipScoring,
                                )
                                is GameState.Scoring -> ScoringScreen(
                                    entries = s.entries,
                                    onApply = viewModel::applyScoring,
                                    onSkip = viewModel::skipScoring,
                                )
                                is GameState.GameOver -> GameOverScreen(
                                    winner = s.winner,
                                    allPlayers = s.allPlayers,
                                    onNewGame = viewModel::startNewGame,
                                    onHome = viewModel::goHome,
                                )
                                is GameState.Error -> ErrorScreen(
                                    message = s.message,
                                    onRetry = viewModel::dismissError,
                                )
                            }

                            (spotifyState as? SpotifyState.Error)?.let { err ->
                                SpotifyBanner(err.message, onRetry = viewModel::retryConnect)
                            }

                            if (flashAlpha > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.White.copy(alpha = flashAlpha))
                                )
                            }
                        }
                    }
                }
            }
        }

        requestSpotifyAuth()
    }

    private val spotifyAuthRequestCode = 1337

    private fun requestSpotifyAuth() {
        val request = AuthorizationRequest.Builder(
            BuildConfig.SPOTIFY_CLIENT_ID,
            AuthorizationResponse.Type.TOKEN,
            "hitsterclone://callback",
        ).setScopes(arrayOf("app-remote-control", "user-modify-playback-state")).build()
        AuthorizationClient.openLoginActivity(this, spotifyAuthRequestCode, request)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == spotifyAuthRequestCode) {
            val response = AuthorizationClient.getResponse(resultCode, data)
            when (response.type) {
                AuthorizationResponse.Type.TOKEN -> {
                    Log.i("MainActivity", "Spotify auth granted, connecting App Remote")
                    (application as HitsterApp).spotify.connect()
                }
                AuthorizationResponse.Type.ERROR ->
                    Log.w("MainActivity", "Spotify auth error: ${response.error}")
                else ->
                    Log.i("MainActivity", "Spotify auth cancelled")
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorScreen(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("Vissza") }
    }
}

@Composable
private fun BoxScope.SpotifyBanner(message: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry) { Text("Újra") }
        }
    }
}
