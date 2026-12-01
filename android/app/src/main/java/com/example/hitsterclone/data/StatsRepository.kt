package com.example.hitsterclone.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "StatsRepository"
private const val DEFAULT_BASE_URL = "http://192.168.21.60:8086"

data class LeaderboardEntry(
    val playerId: String,
    val playerName: String,
    val gamesPlayed: Int,
    val wins: Int,
    val totalScore: Int,
    val avgScore: Double,
    val bestScore: Int,
    val lastPlayedAtSec: Long,
)

data class GameRecord(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val winnerPlayerId: String?,
    val winnerPlayerName: String?,
    val winTarget: Int,
    val cardsPerPlayer: Int,
    val players: List<GamePlayerRecord>,
)

data class GamePlayerRecord(
    val id: String,
    val name: String,
    val score: Int,
    val isWinner: Boolean,
)

data class GameSummary(
    val totalGames: Int,
    val totalPlayers: Int,
    val totalCards: Int,
    val lastGameAt: Long?,
)

class StatsRepository(
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Records a finished game. Best-effort — logs and swallows errors so a
     * failed POST never blocks the celebration screen.
     */
    suspend fun recordGame(
        startedAt: Long,
        endedAt: Long,
        winner: Player?,
        players: List<Player>,
        winTarget: Int,
        cardsPerPlayer: Int,
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val playersArray = JSONArray()
            for (p in players) {
                playersArray.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("score", p.score)
                })
            }

            val body = JSONObject().apply {
                put("started_at", startedAt)
                put("ended_at", endedAt)
                put("winner_player_id", winner?.id)
                put("winner_player_name", winner?.name)
                put("win_target", winTarget)
                put("cards_per_player", cardsPerPlayer)
                put("players", playersArray)
            }.toString()

            val req = Request.Builder()
                .url("$baseUrl/games")
                .post(body.toRequestBody("application/json".toMediaTypeOrNull()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("recordGame: HTTP ${resp.code} ${resp.message}")
                }
                val jsonText = resp.body?.string() ?: throw IOException("empty body")
                val json = JSONObject(jsonText)
                json.optLong("game_id", -1L)
            }
        }.onFailure { e ->
            Log.w(TAG, "recordGame failed: ${e.message}")
        }
    }

    suspend fun fetchLeaderboard(): Result<List<LeaderboardEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/stats/leaderboard").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string() ?: throw IOException("empty"))
                val arr = json.getJSONArray("leaderboard")
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(LeaderboardEntry(
                            playerId = o.getString("player_id"),
                            playerName = o.getString("player_name"),
                            gamesPlayed = o.getInt("games_played"),
                            wins = o.getInt("wins"),
                            totalScore = o.getInt("total_score"),
                            avgScore = o.optDouble("avg_score", 0.0),
                            bestScore = o.optInt("best_score", 0),
                            lastPlayedAtSec = o.optLong("last_played_at", 0L),
                        ))
                    }
                }
            }
        }
    }

    suspend fun fetchRecentGames(limit: Int = 20): Result<List<GameRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/games?limit=$limit").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string() ?: throw IOException("empty"))
                val arr = json.getJSONArray("games")
                buildList {
                    for (i in 0 until arr.length()) {
                        val g = arr.getJSONObject(i)
                        val playersArr = g.getJSONArray("players")
                        val players = buildList {
                            for (j in 0 until playersArr.length()) {
                                val p = playersArr.getJSONObject(j)
                                add(GamePlayerRecord(
                                    id = p.getString("id"),
                                    name = p.getString("name"),
                                    score = p.getInt("score"),
                                    isWinner = p.getInt("is_winner") == 1,
                                ))
                            }
                        }
                        add(GameRecord(
                            id = g.getLong("id"),
                            startedAt = g.getLong("started_at"),
                            endedAt = g.getLong("ended_at"),
                            durationMs = g.getLong("duration_ms"),
                            winnerPlayerId = if (g.isNull("winner_player_id")) null else g.getString("winner_player_id"),
                            winnerPlayerName = if (g.isNull("winner_player_name")) null else g.getString("winner_player_name"),
                            winTarget = g.getInt("win_target"),
                            cardsPerPlayer = g.getInt("cards_per_player"),
                            players = players,
                        ))
                    }
                }
            }
        }
    }

    suspend fun fetchSummary(): Result<GameSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/stats/summary").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string() ?: throw IOException("empty"))
                GameSummary(
                    totalGames = json.getInt("total_games"),
                    totalPlayers = json.getInt("total_players"),
                    totalCards = json.getInt("total_cards"),
                    lastGameAt = if (json.isNull("last_game_at")) null else json.getLong("last_game_at"),
                )
            }
        }
    }
}
