package com.example.hitsterclone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hitsterclone.data.Player
import com.example.hitsterclone.data.PlayerColors
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import java.util.concurrent.TimeUnit

@Composable
fun GameOverScreen(
    winner: Player,
    allPlayers: List<Player>,
    onNewGame: () -> Unit,
    onHome: () -> Unit,
) {
    val winnerColor = PlayerColors.colorFor(winner.colorIndex)

    val parties = listOf(
        Party(
            speed = 0f,
            maxSpeed = 30f,
            damping = 0.9f,
            spread = 100,
            angle = 270,
            colors = listOf(
                winnerColor.value.toLong().toInt(),
                Color(0xFFFFFFFF).value.toLong().toInt(),
                Color(0xFFFFD700).value.toLong().toInt(),
                Color(0xFFFF6B35).value.toLong().toInt(),
            ),
            position = Position.Relative(0.5, 0.0),
            emitter = Emitter(duration = 5, TimeUnit.SECONDS).perSecond(40),
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        winnerColor.copy(alpha = 0.25f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(40.dp))

            Text(
                text = "🏆",
                fontSize = 80.sp,
            )
            Text(
                text = "GYŐZTES",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 4.sp,
            )

            Box(
                modifier = Modifier
                    .size(140.dp)
                    .clip(CircleShape)
                    .background(winnerColor),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = winner.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    color = Color.White,
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Black,
                )
            }

            Text(
                text = winner.name,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = winnerColor,
            )

            Text(
                text = "${winner.score} pont",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )

            Spacer(Modifier.height(16.dp))

            // Other players' scores
            val others = allPlayers
                .filter { it.id != winner.id }
                .sortedByDescending { it.score }
            if (others.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Eredmények",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                        )
                        others.forEachIndexed { i, player ->
                            OtherPlayerRow(rank = i + 2, player = player)
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = onNewGame,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = winnerColor),
            ) {
                Text("Új játszma", fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) {
                Text("Vissza a főmenübe")
            }
        }

        // Konfetti rains from the top
        KonfettiView(
            modifier = Modifier.fillMaxSize(),
            parties = parties,
        )
    }
}

@Composable
private fun OtherPlayerRow(rank: Int, player: Player) {
    val accent = PlayerColors.colorFor(player.colorIndex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 8.dp),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = player.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = player.name,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${player.score} pt",
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
