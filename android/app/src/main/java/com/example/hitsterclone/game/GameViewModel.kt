package com.example.hitsterclone.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.hitsterclone.data.Card
import com.example.hitsterclone.data.HitsterRepository
import com.example.hitsterclone.data.Player
import com.example.hitsterclone.data.PlayerColors
import com.example.hitsterclone.data.PlayerStore
import com.example.hitsterclone.data.SettingsStore
import com.example.hitsterclone.data.StatsRepository
import com.example.hitsterclone.spotify.SpotifyController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RoundEntry(
    val card: Card,
    val player: Player,
)

sealed interface GameState {
    data object Home : GameState
    data object Scanning : GameState
    data object Loading : GameState
    data class Playing(
        val entries: List<RoundEntry>,
        val current: RoundEntry,
        val paused: Boolean,
        val roundTarget: Int,
    ) : GameState
    data class ArReveal(val entries: List<RoundEntry>) : GameState
    data class Scoring(val entries: List<RoundEntry>) : GameState
    data class GameOver(val winner: Player, val allPlayers: List<Player>) : GameState
    data class Error(val message: String) : GameState
}

class GameViewModel(
    private val repo: HitsterRepository,
    private val spotify: SpotifyController,
    private val playerStore: PlayerStore,
    private val settingsStore: SettingsStore,
    private val statsRepo: StatsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<GameState>(GameState.Home)
    val state: StateFlow<GameState> = _state.asStateFlow()

    private val _players = MutableStateFlow(playerStore.load())
    val players: StateFlow<List<Player>> = _players.asStateFlow()

    private val _currentRound = MutableStateFlow<List<RoundEntry>>(emptyList())
    val currentRound: StateFlow<List<RoundEntry>> = _currentRound.asStateFlow()

    private val _scanEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val scanEvents: SharedFlow<Unit> = _scanEvents.asSharedFlow()

    private val _winTarget = MutableStateFlow(settingsStore.winTarget)
    val winTarget: StateFlow<Int> = _winTarget.asStateFlow()

    private val _cardsPerPlayer = MutableStateFlow(settingsStore.cardsPerPlayer)
    val cardsPerPlayer: StateFlow<Int> = _cardsPerPlayer.asStateFlow()

    private val _currentPlayingCardId = MutableStateFlow<String?>(null)
    val currentPlayingCardId: StateFlow<String?> = _currentPlayingCardId.asStateFlow()

    // Stats overlay flag (orthogonal to game state)
    private val _showingStats = MutableStateFlow(false)
    val showingStats: StateFlow<Boolean> = _showingStats.asStateFlow()

    val spotifyState = spotify.state

    private var roundTarget: Int = _cardsPerPlayer.value

    // Set when a "game" (one continuous play session toward winTarget) begins
    // — i.e. when scores are 0 and Játék is tapped. Cleared on GameOver record.
    private var gameStartTime: Long = 0L

    fun nextPlayer(): Player? {
        val list = _players.value
        if (list.isEmpty()) return null
        return list[_currentRound.value.size % list.size]
    }

    // ----- Player management -----

    fun addPlayer(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        if (_players.value.any { it.name.equals(trimmed, ignoreCase = true) }) return
        val usedColors = _players.value.map { it.colorIndex }.toSet()
        val nextColor = (0 until PlayerColors.palette.size).firstOrNull { it !in usedColors }
            ?: (_players.value.size % PlayerColors.palette.size)
        val newPlayer = Player(name = trimmed, colorIndex = nextColor)
        val updated = _players.value + newPlayer
        _players.value = updated
        playerStore.save(updated)
    }

    fun removePlayer(playerId: String) {
        val updated = _players.value.filter { it.id != playerId }
        _players.value = updated
        playerStore.save(updated)
    }

    fun resetScores() {
        val updated = _players.value.map { it.copy(score = 0) }
        _players.value = updated
        playerStore.save(updated)
        gameStartTime = 0L
    }

    // ----- Settings -----

    fun setWinTarget(target: Int) {
        val safe = target.coerceIn(1, 20)
        _winTarget.value = safe
        settingsStore.winTarget = safe
    }

    fun setCardsPerPlayer(n: Int) {
        val safe = n.coerceIn(1, 15)
        _cardsPerPlayer.value = safe
        settingsStore.cardsPerPlayer = safe
    }

    fun showStats() { _showingStats.value = true }
    fun hideStats() { _showingStats.value = false }

    // ----- Game flow -----

    fun startGame() {
        if (_players.value.isEmpty()) return
        // Mark the start of a "game session" — only on first round of fresh scores
        if (gameStartTime == 0L || _players.value.all { it.score == 0 }) {
            gameStartTime = System.currentTimeMillis()
        }
        roundTarget = _players.value.size * _cardsPerPlayer.value
        _currentRound.value = emptyList()
        _currentPlayingCardId.value = null
        _state.value = GameState.Scanning
    }

    fun startNewGame() {
        resetScores()
        _state.value = GameState.Home
    }

    fun goHome() {
        spotify.pause()
        _currentRound.value = emptyList()
        _currentPlayingCardId.value = null
        _state.value = GameState.Home
    }

    fun onScanned(raw: String) {
        if (_state.value !is GameState.Scanning) return
        if (_currentRound.value.size >= roundTarget) return

        _scanEvents.tryEmit(Unit)
        _state.value = GameState.Loading

        viewModelScope.launch {
            repo.lookup(raw)
                .onSuccess { card ->
                    val existing = _currentRound.value.firstOrNull { it.card.id == card.id }
                    val entry = existing ?: run {
                        val player = nextPlayer() ?: Player(name = "Player")
                        RoundEntry(card = card, player = player)
                            .also { _currentRound.value = _currentRound.value + it }
                    }
                    _state.value = GameState.Playing(
                        entries = _currentRound.value,
                        current = entry,
                        paused = false,
                        roundTarget = roundTarget,
                    )
                    spotify.play(card.spotify_uri)
                }
                .onFailure { e ->
                    val msg = when {
                        e.message?.contains("404") == true -> "Ismeretlen kártya"
                        else -> "Nem érhető el a szerver"
                    }
                    _state.value = GameState.Error(msg)
                }
        }
    }

    fun togglePause() {
        val s = _state.value
        if (s is GameState.Playing) {
            if (s.paused) spotify.resume() else spotify.pause()
            _state.value = s.copy(paused = !s.paused)
        }
    }

    fun replayCurrent() {
        val s = _state.value
        if (s is GameState.Playing) {
            spotify.play(s.current.card.spotify_uri)
            if (s.paused) _state.value = s.copy(paused = false)
        }
    }

    fun nextCard() {
        spotify.pause()
        _state.value = GameState.Scanning
    }

    fun revealAll() {
        if (_currentRound.value.size < roundTarget) return
        spotify.pause()
        _currentPlayingCardId.value = null
        _state.value = GameState.ArReveal(_currentRound.value)
    }

    fun playCard(cardId: String) {
        val entry = _currentRound.value.firstOrNull { it.card.id == cardId } ?: return
        spotify.play(entry.card.spotify_uri)
        _currentPlayingCardId.value = cardId
    }

    fun goToScoring() {
        if (_currentRound.value.isEmpty()) { goHome(); return }
        _state.value = GameState.Scoring(_currentRound.value)
    }

    fun applyScoring(judgements: Map<String, Boolean>) {
        val pointsPerPlayer = mutableMapOf<String, Int>()
        _currentRound.value.forEach { entry ->
            if (judgements[entry.card.id] == true) {
                pointsPerPlayer[entry.player.id] = (pointsPerPlayer[entry.player.id] ?: 0) + 1
            }
        }
        applyAndAdvance(pointsPerPlayer)
    }

    fun applyArVerdicts(passedPlayerIds: Set<String>) {
        val pointsPerPlayer = passedPlayerIds.associateWith { 1 }
        applyAndAdvance(pointsPerPlayer)
    }

    private fun applyAndAdvance(pointsPerPlayer: Map<String, Int>) {
        val updated = _players.value.map { p ->
            p.copy(score = p.score + (pointsPerPlayer[p.id] ?: 0))
        }
        _players.value = updated
        playerStore.save(updated)
        _currentRound.value = emptyList()
        _currentPlayingCardId.value = null

        val winner = checkWinCondition(updated)
        if (winner != null) {
            _state.value = GameState.GameOver(winner = winner, allPlayers = updated)
            recordGameHistory(winner = winner, finalPlayers = updated)
        } else {
            _state.value = GameState.Home
        }
    }

    private fun recordGameHistory(winner: Player, finalPlayers: List<Player>) {
        val started = gameStartTime
        if (started == 0L) return  // Shouldn't happen, but guard anyway
        val ended = System.currentTimeMillis()
        val target = _winTarget.value
        val cpp = _cardsPerPlayer.value
        // Reset start so the next game has a fresh timestamp on its first round
        gameStartTime = 0L

        viewModelScope.launch {
            statsRepo.recordGame(
                startedAt = started,
                endedAt = ended,
                winner = winner,
                players = finalPlayers,
                winTarget = target,
                cardsPerPlayer = cpp,
            )
            // Errors are logged inside the repo, not surfaced to UI
        }
    }

    private fun checkWinCondition(players: List<Player>): Player? {
        val target = _winTarget.value
        val candidates = players.filter { it.score >= target }
        if (candidates.isEmpty()) return null
        val maxScore = candidates.maxOf { it.score }
        val topPlayers = candidates.filter { it.score == maxScore }
        return if (topPlayers.size == 1) topPlayers[0] else null
    }

    fun skipScoring() {
        _currentRound.value = emptyList()
        _currentPlayingCardId.value = null
        _state.value = GameState.Home
    }

    fun dismissError() {
        _state.value = GameState.Scanning
    }

    fun retryConnect() {
        spotify.connect()
    }

    class Factory(
        private val repo: HitsterRepository,
        private val spotify: SpotifyController,
        private val playerStore: PlayerStore,
        private val settingsStore: SettingsStore,
        private val statsRepo: StatsRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GameViewModel(repo, spotify, playerStore, settingsStore, statsRepo) as T
        }
    }
}
