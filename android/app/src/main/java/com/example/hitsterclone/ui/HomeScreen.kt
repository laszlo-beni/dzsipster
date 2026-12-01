package com.example.hitsterclone.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hitsterclone.R
import com.example.hitsterclone.data.Player
import com.example.hitsterclone.data.PlayerColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    players: List<Player>,
    winTarget: Int,
    cardsPerPlayer: Int,
    onStartGame: () -> Unit,
    onAddPlayer: (String) -> Unit,
    onRemovePlayer: (String) -> Unit,
    onResetScores: () -> Unit,
    onSetWinTarget: (Int) -> Unit,
    onSetCardsPerPlayer: (Int) -> Unit,
    onOpenStats: () -> Unit,
) {
    var addingPlayer by rememberSaveable { mutableStateOf(false) }
    var newPlayerName by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(40.dp))

            Image(
                painter = painterResource(id = R.mipmap.ic_launcher),
                contentDescription = "Dzsipster",
                modifier = Modifier
                    .size(110.dp)
                    .clip(RoundedCornerShape(22.dp)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Dzsipster",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )

            Spacer(Modifier.height(18.dp))

            // ----- Players card -----
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Játékosok",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))

                    if (players.isEmpty() && !addingPlayer) {
                        Text(
                            text = "Adj hozzá legalább egy játékost.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    players.forEach { player ->
                        PlayerRow(
                            player = player,
                            onRemove = { onRemovePlayer(player.id) },
                        )
                    }

                    if (addingPlayer) {
                        OutlinedTextField(
                            value = newPlayerName,
                            onValueChange = { newPlayerName = it.take(30) },
                            label = { Text("Név") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                if (newPlayerName.isNotBlank()) {
                                    onAddPlayer(newPlayerName)
                                    newPlayerName = ""
                                }
                                addingPlayer = false
                            }),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (newPlayerName.isNotBlank()) {
                                        onAddPlayer(newPlayerName)
                                        newPlayerName = ""
                                    }
                                    addingPlayer = false
                                },
                            ) { Text("Hozzáadás") }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    newPlayerName = ""
                                    addingPlayer = false
                                },
                            ) { Text("Mégse") }
                        }
                        LaunchedEffect(Unit) { focusRequester.requestFocus() }
                    } else {
                        TextButton(
                            onClick = { addingPlayer = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Új játékos")
                        }
                    }

                    if (players.any { it.score > 0 }) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = onResetScores,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(
                                "Pontok törlése",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ----- Game mode card -----
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Játékmód",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = "Kártya / játékos",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    val cpChoices = listOf(3, 5, 7)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        cpChoices.forEachIndexed { i, n ->
                            SegmentedButton(
                                selected = cardsPerPlayer == n,
                                onClick = { onSetCardsPerPlayer(n) },
                                shape = SegmentedButtonDefaults.itemShape(index = i, count = cpChoices.size),
                            ) {
                                Text(when (n) {
                                    3 -> "Gyors (3)"
                                    5 -> "Klasszikus (5)"
                                    7 -> "Epikus (7)"
                                    else -> "$n"
                                })
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = "Cél pont",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    val wtChoices = listOf(3, 5, 7, 10)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        wtChoices.forEachIndexed { i, target ->
                            SegmentedButton(
                                selected = winTarget == target,
                                onClick = { onSetWinTarget(target) },
                                shape = SegmentedButtonDefaults.itemShape(index = i, count = wtChoices.size),
                            ) {
                                Text("$target")
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val totalCards = players.size * cardsPerPlayer
                    if (players.isNotEmpty()) {
                        Text(
                            text = "Egy kör: $totalCards kártya • Az nyer, aki előbb eléri a $winTarget pontot",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Button(
                onClick = onStartGame,
                enabled = players.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp),
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(
                    text = "Játék",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(32.dp))
        }

        // Stats icon — top right corner
        IconButton(
            onClick = onOpenStats,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp, end = 16.dp)
                .size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Insights,
                contentDescription = "Statisztikák",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PlayerRow(
    player: Player,
    onRemove: () -> Unit,
) {
    val accent = PlayerColors.colorFor(player.colorIndex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = player.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = player.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = "${player.score} pt",
            style = MaterialTheme.typography.bodyMedium,
            color = if (player.score > 0) accent
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Eltávolítás",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
