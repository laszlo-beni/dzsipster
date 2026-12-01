package com.example.hitsterclone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hitsterclone.data.GameRecord
import com.example.hitsterclone.data.LeaderboardEntry
import com.example.hitsterclone.data.PlayerColors
import com.example.hitsterclone.data.Player
import com.example.hitsterclone.data.StatsRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    statsRepo: StatsRepository,
    players: List<Player>,
    onBack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var leaderboard by remember { mutableStateOf<List<LeaderboardEntry>>(emptyList()) }
    var recentGames by remember { mutableStateOf<List<GameRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    // Map player id → color index from local roster (best effort).
    val colorMap = remember(players) { players.associate { it.id to it.colorIndex } }

    LaunchedEffect(refreshKey) {
        loading = true
        errorMsg = null
        val lbResult = statsRepo.fetchLeaderboard()
        val gamesResult = statsRepo.fetchRecentGames(50)
        leaderboard = lbResult.getOrDefault(emptyList())
        recentGames = gamesResult.getOrDefault(emptyList())
        val lbErr = lbResult.exceptionOrNull()
        val gErr = gamesResult.exceptionOrNull()
        if (lbErr != null && gErr != null) {
            errorMsg = "Nem érhető el a szerver"
        }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statisztikák", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Vissza")
                    }
                },
                actions = {
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Frissítés")
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Ranglista") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Játszmák") },
                )
            }

            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                errorMsg != null && leaderboard.isEmpty() && recentGames.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(errorMsg!!, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { refreshKey++ }) { Text("Újra") }
                        }
                    }
                }
                else -> {
                    when (selectedTab) {
                        0 -> LeaderboardTab(leaderboard, colorMap)
                        1 -> RecentGamesTab(recentGames, colorMap)
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderboardTab(
    entries: List<LeaderboardEntry>,
    colorMap: Map<String, Int>,
) {
    if (entries.isEmpty()) {
        EmptyState("Még nincs egyetlen befejezett játszma sem.\nJátssz egy kört, aztán jöjj vissza!")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(entries) { index, entry ->
            LeaderboardRow(rank = index + 1, entry = entry, colorMap = colorMap)
        }
    }
}

private inline fun <T> androidx.compose.foundation.lazy.LazyListScope.itemsIndexed(
    items: List<T>,
    crossinline itemContent: @Composable (Int, T) -> Unit,
) {
    items(items.size) { i -> itemContent(i, items[i]) }
}

@Composable
private fun LeaderboardRow(
    rank: Int,
    entry: LeaderboardEntry,
    colorMap: Map<String, Int>,
) {
    val color = PlayerColors.colorFor(colorMap[entry.playerId] ?: 0)
    val medal = when (rank) {
        1 -> "🥇"
        2 -> "🥈"
        3 -> "🥉"
        else -> "#$rank"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (rank <= 3)
                color.copy(alpha = 0.12f)
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = medal,
                fontSize = if (rank <= 3) 28.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 44.dp),
            )
            Spacer(Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = entry.playerName.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.playerName,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${entry.gamesPlayed} játék • átlag ${"%.1f".format(entry.avgScore)} pt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${entry.wins}",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = color,
                )
                Text(
                    text = if (entry.wins == 1) "győzelem" else "győzelem",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RecentGamesTab(
    games: List<GameRecord>,
    colorMap: Map<String, Int>,
) {
    if (games.isEmpty()) {
        EmptyState("Még nincsenek játszmák.")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(games) { game ->
            GameRecordCard(game = game, colorMap = colorMap)
        }
    }
}

@Composable
private fun GameRecordCard(
    game: GameRecord,
    colorMap: Map<String, Int>,
) {
    val winnerColor = game.winnerPlayerId?.let { PlayerColors.colorFor(colorMap[it] ?: 0) }
                      ?: MaterialTheme.colorScheme.primary

    val dateFmt = remember { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()) }
    val dateText = remember(game.endedAt) { dateFmt.format(Date(game.endedAt)) }
    val durationText = remember(game.durationMs) { formatDuration(game.durationMs) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "$durationText • cél ${game.winTarget} pt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (game.winnerPlayerName != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🏆", fontSize = 22.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = game.winnerPlayerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = winnerColor,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Players bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                game.players.forEach { p ->
                    val color = PlayerColors.colorFor(colorMap[p.id] ?: 0)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (p.isWinner) color else color.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = p.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = p.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            fontWeight = if (p.isWinner) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text(
                            text = "${p.score} pt",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (p.isWinner) color
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (p.isWinner) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return when {
        minutes < 1 -> "${seconds}mp"
        minutes < 60 -> "${minutes}p ${seconds}mp"
        else -> "${minutes / 60}ó ${minutes % 60}p"
    }
}
