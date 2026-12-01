package com.example.hitsterclone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.hitsterclone.game.RoundEntry

@Composable
fun ScoringScreen(
    entries: List<RoundEntry>,
    onApply: (Map<String, Boolean>) -> Unit,
    onSkip: () -> Unit,
) {
    val judgements = remember { mutableStateMapOf<String, Boolean>() }
    val judgedCount = judgements.size
    val allJudged = judgedCount == entries.size

    Column(modifier = Modifier.fillMaxSize()) {
        // Top bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pontozás",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "$judgedCount / ${entries.size} kártya elbírálva",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onSkip) {
                    Text("Kihagyás")
                }
            }
        }

        // List of round entries
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            items(entries, key = { it.card.id }) { entry ->
                EntryRow(
                    entry = entry,
                    judgement = judgements[entry.card.id],
                    onJudge = { correct ->
                        // tapping the same choice twice clears it
                        if (judgements[entry.card.id] == correct) {
                            judgements.remove(entry.card.id)
                        } else {
                            judgements[entry.card.id] = correct
                        }
                    },
                )
            }
        }

        // Bottom apply button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = { onApply(judgements.toMap()) },
                    enabled = judgedCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    val pointTotal = judgements.count { it.value }
                    val text = when {
                        judgedCount == 0 -> "Jelölj meg legalább egyet"
                        pointTotal == 0 -> "Befejezés (0 pont)"
                        else -> "Befejezés (+$pointTotal pont)"
                    }
                    Text(text, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: RoundEntry,
    judgement: Boolean?,
    onJudge: (Boolean) -> Unit,
) {
    val card = entry.card
    val borderColor = when (judgement) {
        true -> Color(0xFF1DB954)
        false -> Color(0xFFE53935)
        null -> Color.Transparent
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .background(borderColor.copy(alpha = 0.08f), shape = RoundedCornerShape(16.dp)),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2A2A2A)),
                ) {
                    if (card.album_image_url != null) {
                        AsyncImage(
                            model = card.album_image_url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) { Text("🎵", fontSize = 28.sp) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${card.year} · ${card.artist}",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = entry.player.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = entry.player.name,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                JudgeButton(
                    modifier = Modifier.weight(1f),
                    selected = judgement == true,
                    correct = true,
                    label = "Helyes",
                    onClick = { onJudge(true) },
                )
                JudgeButton(
                    modifier = Modifier.weight(1f),
                    selected = judgement == false,
                    correct = false,
                    label = "Rossz",
                    onClick = { onJudge(false) },
                )
            }
        }
    }
}

@Composable
private fun JudgeButton(
    modifier: Modifier = Modifier,
    selected: Boolean,
    correct: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val color = if (correct) Color(0xFF1DB954) else Color(0xFFE53935)
    val icon = if (correct) Icons.Filled.Check else Icons.Filled.Close

    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier.height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color),
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(label, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(label)
        }
    }
}
