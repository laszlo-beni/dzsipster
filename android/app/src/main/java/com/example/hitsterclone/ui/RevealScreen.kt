package com.example.hitsterclone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hitsterclone.data.Player
import com.example.hitsterclone.data.PlayerColors
import com.example.hitsterclone.game.RoundEntry

@Composable
fun PlayingScreen(
    entries: List<RoundEntry>,
    roundTarget: Int,
    paused: Boolean,
    currentPlayer: Player,
    onTogglePause: () -> Unit,
    onReplay: () -> Unit,
    onNextCard: () -> Unit,
    onRevealAll: () -> Unit,
) {
    val cardCount = entries.size
    val isFull = cardCount >= roundTarget
    val playerEntries = entries.count { it.player.id == currentPlayer.id }
    val accent = PlayerColors.colorFor(currentPlayer.colorIndex)

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = accent,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = currentPlayer.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = currentPlayer.name,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "$cardCount / $roundTarget kártya",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(roundTarget) { i ->
                    val color = if (i < cardCount) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(color = color, shape = CircleShape)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "$playerEntries / 5 kártya neked",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = "🎵",
            fontSize = 120.sp,
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onReplay,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Ismétlés",
                        modifier = Modifier.size(28.dp),
                    )
                }
                FilledTonalIconButton(
                    onClick = onTogglePause,
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(
                        imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (paused) "Folytatás" else "Szünet",
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            if (isFull) {
                Button(
                    onClick = onRevealAll,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Text(
                        "Felfedés ($cardCount kártya)",
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Button(
                    onClick = onNextCard,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text("Következő játékos")
                }
                Text(
                    text = "Felfedés akkor elérhető, ha minden játékos beolvasott 5 kártyát.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
