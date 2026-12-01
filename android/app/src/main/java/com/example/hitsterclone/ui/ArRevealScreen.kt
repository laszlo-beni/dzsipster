package com.example.hitsterclone.ui

import android.app.Activity
import android.graphics.Rect
import android.util.Log
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.hitsterclone.data.DecadeColors
import com.example.hitsterclone.data.PlayerColors
import com.example.hitsterclone.game.RoundEntry
import com.example.hitsterclone.util.captureAndSaveScreenshot
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.hitsterclone.data.CardCode

private const val TAG = "ArRevealScreen"
private const val SMOOTH_FACTOR = 0.35f
private const val FADE_GRACE_MS = 200L
private const val FADE_DURATION_MS = 600L
private const val DROP_THRESHOLD_MS = 1500L
private const val VISIBLE_THRESHOLD_MS = 400L
private const val BURST_DURATION_MS = 650L

private val OVERLAY_WIDTH_DP = 340.dp
private val OVERLAY_HEIGHT_APPROX_DP = 170.dp
private val ALBUM_SIZE_DP = 104.dp
private val GAP_DP = 22.dp

private data class TrackedQr(
    val rect: Rect,
    val lastSeenAt: Long,
)

@Composable
fun ArRevealScreen(
    entries: List<RoundEntry>,
    currentlyPlayingCardId: String?,
    onPlayCard: (String) -> Unit,
    onApply: (Set<String>) -> Unit,
    onManualScoring: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val cardsById = remember(entries) { entries.associateBy { it.card.id } }
    val playersById = remember(entries) { entries.associate { it.player.id to it.player } }
    val entriesByPlayer = remember(entries) { entries.groupBy { it.player.id } }

    val tracked = remember { mutableStateMapOf<String, TrackedQr>() }
    val passedPlayers = remember { mutableStateMapOf<String, Boolean>() }
    val celebratedPlayers = remember { mutableSetOf<String>() }
    val burstedCardIds = remember { mutableStateMapOf<String, Long>() }  // cardId → burst start time
    var celebrationParties by remember { mutableStateOf<List<Party>>(emptyList()) }
    var bannerPlayerName by remember { mutableStateOf<String?>(null) }
    var bannerPlayerColorIndex by remember { mutableIntStateOf(0) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }

    var status by remember { mutableStateOf("Kamera indítása…") }
    var hadError by remember { mutableStateOf(false) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            awaitFrame()
            nowMs = System.currentTimeMillis()
        }
    }

    val barcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE)
                .build()
        )
    }

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            setImageAnalysisAnalyzer(
                ContextCompat.getMainExecutor(context),
                MlKitAnalyzer(
                    listOf(barcodeScanner),
                    CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                    ContextCompat.getMainExecutor(context),
                ) { result ->
                    val detected = result?.getValue(barcodeScanner) ?: emptyList()
                    val now = System.currentTimeMillis()

                    detected.forEach { barcode ->
                        val id = extractId(barcode.rawValue) ?: return@forEach
                        if (id !in cardsById) return@forEach
                        val current = barcode.boundingBox ?: return@forEach

                        // First time we see this card in this AR session → trigger burst
                        if (id !in burstedCardIds) {
                            burstedCardIds[id] = now
                        }

                        val existing = tracked[id]
                        val smoothed = if (existing == null) current
                        else lerpRect(existing.rect, current, SMOOTH_FACTOR)
                        tracked[id] = TrackedQr(smoothed, now)
                    }
                    val toRemove = tracked.entries.filter {
                        now - it.value.lastSeenAt > DROP_THRESHOLD_MS
                    }.map { it.key }
                    toRemove.forEach { tracked.remove(it) }
                }
            )
        }
    }

    LaunchedEffect(lifecycleOwner) {
        try {
            ProcessCameraProvider.getInstance(context).get().unbindAll()
            controller.bindToLifecycle(lifecycleOwner)
            status = "Rendezd a kártyáidat időrendben"
        } catch (e: Exception) {
            hadError = true
            status = "Hiba: ${e.javaClass.simpleName}: ${e.message}"
            Log.e(TAG, "Failed to bind camera", e)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                controller.unbind()
                barcodeScanner.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error during cleanup", e)
            }
        }
    }

    // Chronological-order detection
    LaunchedEffect(nowMs / 250L) {
        entriesByPlayer.forEach { (playerId, playerEntries) ->
            if (passedPlayers[playerId] == true) return@forEach
            val visibleData = playerEntries.mapNotNull { entry ->
                val qr = tracked[entry.card.id] ?: return@mapNotNull null
                if (nowMs - qr.lastSeenAt > VISIBLE_THRESHOLD_MS) return@mapNotNull null
                Triple(qr.rect.centerX(), qr.rect.centerY(), entry.card.year)
            }
            if (visibleData.size == playerEntries.size && playerEntries.size >= 2) {
                val xs = visibleData.map { it.first }
                val ys = visibleData.map { it.second }
                val xRange = xs.max() - xs.min()
                val yRange = ys.max() - ys.min()
                val sortedByPosition = if (xRange >= yRange) {
                    visibleData.sortedBy { it.first }
                } else {
                    visibleData.sortedBy { it.second }
                }
                val years = sortedByPosition.map { it.third }
                val ascending = years.zipWithNext().all { (a, b) -> a <= b }
                val descending = years.zipWithNext().all { (a, b) -> a >= b }
                if (ascending || descending) {
                    passedPlayers[playerId] = true
                }
            }
        }
    }

    // Celebration trigger
    LaunchedEffect(passedPlayers.toMap()) {
        passedPlayers.forEach { (playerId, passed) ->
            if (passed && playerId !in celebratedPlayers) {
                celebratedPlayers.add(playerId)
                val player = playersById[playerId] ?: return@forEach
                bannerPlayerName = player.name
                bannerPlayerColorIndex = player.colorIndex
                val accentColor = PlayerColors.colorFor(player.colorIndex)
                celebrationParties = celebrationParties + Party(
                    speed = 0f,
                    maxSpeed = 32f,
                    damping = 0.9f,
                    spread = 360,
                    angle = 270,
                    colors = listOf(
                        accentColor.value.toLong().toInt(),
                        Color(0xFFFFFFFF).value.toLong().toInt(),
                        Color(0xFFFFD700).value.toLong().toInt(),
                        Color(0xFF1DB954).value.toLong().toInt(),
                    ),
                    position = Position.Relative(0.5, 0.35),
                    emitter = Emitter(duration = 350, TimeUnit.MILLISECONDS).max(180),
                )
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                delay(80)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                delay(80)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                delay(2200)
                bannerPlayerName = null
            }
        }
    }

    LaunchedEffect(celebrationParties.size) {
        if (celebrationParties.isNotEmpty()) {
            delay(5000)
            celebrationParties = celebrationParties.drop(1)
        }
    }

    val visibleCount = tracked.count { (_, qr) -> nowMs - qr.lastSeenAt < VISIBLE_THRESHOLD_MS }
    val passedCount = passedPlayers.count { it.value }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    this.controller = controller
                }
            },
        )

        // Stem lines + year-sequence arrows
        Canvas(modifier = Modifier.fillMaxSize()) {
            val overlayWidthPx = OVERLAY_WIDTH_DP.toPx()
            val overlayHeightPx = OVERLAY_HEIGHT_APPROX_DP.toPx()
            val gapPx = GAP_DP.toPx()

            entries.forEach { entry ->
                val qr = tracked[entry.card.id] ?: return@forEach
                val timeSince = nowMs - qr.lastSeenAt
                val fadeAlpha = computeFadeAlpha(timeSince)
                if (fadeAlpha < 0.02f) return@forEach

                val qrCenterX = qr.rect.centerX().toFloat()
                val qrTop = qr.rect.top.toFloat()
                val qrBottom = qr.rect.bottom.toFloat()

                val preferredTopAbove = qrTop - gapPx - overlayHeightPx
                val placeAbove = preferredTopAbove >= 0
                val stemStartY = if (placeAbove) qrTop else qrBottom
                val stemEndY = if (placeAbove) qrTop - gapPx else qrBottom + gapPx

                drawLine(
                    brush = Brush.verticalGradient(
                        colors = if (placeAbove)
                            listOf(
                                Color(0xFF1DB954).copy(alpha = fadeAlpha * 0.9f),
                                Color(0xFF1DB954).copy(alpha = fadeAlpha * 0.2f),
                            )
                        else
                            listOf(
                                Color(0xFF1DB954).copy(alpha = fadeAlpha * 0.2f),
                                Color(0xFF1DB954).copy(alpha = fadeAlpha * 0.9f),
                            ),
                        startY = stemStartY,
                        endY = stemEndY,
                    ),
                    start = Offset(qrCenterX, stemStartY),
                    end = Offset(qrCenterX, stemEndY),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round,
                )
            }

            entriesByPlayer.forEach { (_, playerEntries) ->
                val visible = playerEntries.mapNotNull { entry ->
                    val qr = tracked[entry.card.id] ?: return@mapNotNull null
                    val timeSince = nowMs - qr.lastSeenAt
                    if (timeSince > VISIBLE_THRESHOLD_MS) return@mapNotNull null
                    val alpha = computeFadeAlpha(timeSince)
                    if (alpha < 0.5f) return@mapNotNull null
                    Triple(qr.rect, entry.card.year, alpha)
                }
                if (visible.size < 2) return@forEach
                val xs = visible.map { it.first.centerX() }
                val ys = visible.map { it.first.centerY() }
                val xRange = xs.max() - xs.min()
                val yRange = ys.max() - ys.min()
                val sorted = if (xRange >= yRange) {
                    visible.sortedBy { it.first.centerX() }
                } else {
                    visible.sortedBy { it.first.centerY() }
                }
                sorted.zipWithNext().forEach { (a, b) ->
                    val (rectA, yearA, alphaA) = a
                    val (rectB, yearB, alphaB) = b
                    val combinedAlpha = minOf(alphaA, alphaB)
                    val isForward = yearA <= yearB
                    val color = if (isForward) Color(0xFF1DB954) else Color(0xFFE53935)
                    drawArrow(
                        start = Offset(rectA.centerX().toFloat(), rectA.centerY().toFloat()),
                        end = Offset(rectB.centerX().toFloat(), rectB.centerY().toFloat()),
                        rectAHalfSize = rectA.width().coerceAtMost(rectA.height()) / 2f,
                        rectBHalfSize = rectB.width().coerceAtMost(rectB.height()) / 2f,
                        color = color.copy(alpha = combinedAlpha * 0.85f),
                        strokeWidth = 8f,
                    )
                }
            }
        }

        // Album cover bursts — rendered BELOW the callouts so the callout settles "on top"
        burstedCardIds.forEach { (cardId, burstStartMs) ->
            val elapsed = nowMs - burstStartMs
            if (elapsed in 0..BURST_DURATION_MS) {
                val qr = tracked[cardId]
                val card = cardsById[cardId]?.card
                if (qr != null && card != null) {
                    key("burst-$cardId") {
                        AlbumCoverBurst(
                            qrRect = qr.rect,
                            albumUrl = card.album_image_url,
                            elapsedMs = elapsed,
                        )
                    }
                }
            }
        }

        // Card callouts
        entries.forEach { entry ->
            val qr = tracked[entry.card.id]
            if (qr != null) {
                val timeSince = nowMs - qr.lastSeenAt
                val fadeAlpha = computeFadeAlpha(timeSince)
                if (fadeAlpha > 0.02f) {
                    key(entry.card.id) {
                        CardCallout(
                            entry = entry,
                            qrRect = qr.rect,
                            externalAlpha = fadeAlpha,
                            playerPassed = passedPlayers[entry.player.id] == true,
                            isPlaying = currentlyPlayingCardId == entry.card.id,
                            onTap = { onPlayCard(entry.card.id) },
                        )
                    }
                }
            }
        }

        // Konfetti (above all the AR stuff)
        if (celebrationParties.isNotEmpty()) {
            KonfettiView(
                modifier = Modifier.fillMaxSize(),
                parties = celebrationParties,
            )
        }

        // Top: status + scoreboard + screenshot button
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 32.dp, start = 12.dp, end = 12.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                // Status pill
                Surface(
                    color = if (hadError) Color(0xCC8B0000) else Color(0xCC000000),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(status, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        if (!hadError) {
                            Text(
                                text = "$visibleCount kártya látható",
                                color = Color(0xFFCCCCCC),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                // Screenshot button
                FilledIconButton(
                    onClick = {
                        activity?.let {
                            captureAndSaveScreenshot(it) { success, err ->
                                snackbarMessage = if (success) "Mentve a galériába"
                                else "Mentés hiba: ${err ?: "ismeretlen"}"
                            }
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xCC1DB954),
                    ),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = "Mentés galériába",
                        tint = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            // Scoreboard
            Surface(
                color = Color(0xE61B1B1B),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    entriesByPlayer.forEach { (playerId, playerEntries) ->
                        val player = playersById[playerId] ?: return@forEach
                        val passed = passedPlayers[playerId] == true
                        val visibleEntriesForPlayer = playerEntries.mapNotNull { entry ->
                            val qr = tracked[entry.card.id]
                            if (qr != null && nowMs - qr.lastSeenAt < VISIBLE_THRESHOLD_MS) {
                                qr.rect.centerX() to entry.card.year
                            } else null
                        }
                        val sortedYears = if (visibleEntriesForPlayer.size >= 2) {
                            visibleEntriesForPlayer.sortedBy { it.first }.map { it.second }
                        } else null
                        ScoreboardRow(
                            playerName = player.name,
                            playerColor = PlayerColors.colorFor(player.colorIndex),
                            passed = passed,
                            visibleCount = visibleEntriesForPlayer.size,
                            totalCount = playerEntries.size,
                            visibleYears = sortedYears,
                        )
                    }
                }
            }
        }

        // Bottom: buttons
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = {
                    val passedIds = passedPlayers.filter { it.value }.keys.toSet()
                    onApply(passedIds)
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text(
                    text = if (passedCount == 0) "Befejezés (0 pont)"
                    else "Befejezés (+$passedCount pont)",
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(onClick = onManualScoring) {
                    Text("Kézi pontozás", color = Color.White)
                }
                TextButton(onClick = onExit) {
                    Text("Kilépés", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        // Celebration banner
        AnimatedVisibility(
            visible = bannerPlayerName != null,
            enter = scaleIn(initialScale = 0.6f) + fadeIn(),
            exit = scaleOut(targetScale = 0.8f) + fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val accent = PlayerColors.colorFor(bannerPlayerColorIndex)
            Surface(
                color = accent,
                shape = RoundedCornerShape(28.dp),
                shadowElevation = 24.dp,
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = "🎉", fontSize = 48.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = bannerPlayerName ?: "",
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "Helyes sorrend!",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "+1 pont",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Snackbar for screenshot feedback
        snackbarMessage?.let { msg ->
            LaunchedEffect(msg) {
                delay(2200)
                snackbarMessage = null
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp, start = 24.dp, end = 24.dp),
                color = Color(0xEE2A2A2A),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * Album cover "burst" — eye-candy that fires when a QR is first detected.
 * The cover appears at the QR's center, scales up to ~180dp while rotating slightly,
 * then fades out as the regular overlay materializes.
 */
@Composable
private fun AlbumCoverBurst(
    qrRect: Rect,
    albumUrl: String?,
    elapsedMs: Long,
) {
    val density = LocalDensity.current
    val progress = (elapsedMs.toFloat() / BURST_DURATION_MS).coerceIn(0f, 1f)

    // Size grows then plateaus
    val sizeDp = 80.dp + (110.dp - 80.dp) * easeOutQuart(progress.coerceAtMost(0.5f) * 2f)
    val sizePx = with(density) { sizeDp.toPx().toInt() }

    // Alpha holds at full for first ~30% then fades out
    val alpha = when {
        progress < 0.35f -> 1f
        else -> (1f - (progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
    }
    if (alpha < 0.02f) return

    val rotation = progress * 20f  // gently rotate as it bursts
    val offsetX = qrRect.centerX() - sizePx / 2
    val offsetY = qrRect.centerY() - sizePx / 2

    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX, offsetY) }
            .size(sizeDp)
            .graphicsLayer {
                this.alpha = alpha
                rotationZ = rotation
                shadowElevation = 24f
            }
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1B1B1B)),
    ) {
        if (albumUrl != null) {
            AsyncImage(
                model = albumUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text("🎵", fontSize = 48.sp)
            }
        }
    }
}

@Composable
private fun ScoreboardRow(
    playerName: String,
    playerColor: Color,
    passed: Boolean,
    visibleCount: Int,
    totalCount: Int,
    visibleYears: List<Int>?,
) {
    val rowColor = if (passed) playerColor.copy(alpha = 0.20f) else Color.Transparent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowColor, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(playerColor),
                contentAlignment = Alignment.Center,
            ) {
                if (passed) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Text(
                        text = playerName.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = playerName,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    passed -> "+1 pont ✓"
                    visibleCount == 0 -> "várakozik"
                    visibleCount < totalCount -> "$visibleCount / $totalCount"
                    else -> "rossz sorrend"
                },
                color = when {
                    passed -> playerColor
                    visibleCount == totalCount -> Color(0xFFE53935)
                    else -> Color(0xFFAAAAAA)
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        }
        if (!visibleYears.isNullOrEmpty()) {
            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier.padding(start = 34.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                visibleYears.forEachIndexed { i, year ->
                    if (i > 0) {
                        val prev = visibleYears[i - 1]
                        val arrowOk = prev <= year
                        Text(
                            text = if (arrowOk) "→" else "↓",
                            color = if (arrowOk) Color(0xFF1DB954) else Color(0xFFE53935),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = year.toString(),
                        color = Color(0xFFCCCCCC),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CardCallout(
    entry: RoundEntry,
    qrRect: Rect,
    externalAlpha: Float,
    playerPassed: Boolean,
    isPlaying: Boolean,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val card = entry.card
    val playerColor = PlayerColors.colorFor(entry.player.colorIndex)
    val decadeColor = DecadeColors.forYear(card.year)

    val overlayWidthPx = with(density) { OVERLAY_WIDTH_DP.toPx().toInt() }
    val overlayHeightPx = with(density) { OVERLAY_HEIGHT_APPROX_DP.toPx().toInt() }
    val gapPx = with(density) { GAP_DP.toPx().toInt() }

    val qrCenterX = qrRect.centerX()
    val qrTop = qrRect.top
    val qrBottom = qrRect.bottom

    val preferredTopAbove = qrTop - gapPx - overlayHeightPx
    val placeAbove = preferredTopAbove >= 0
    val overlayTopPx = if (placeAbove) preferredTopAbove else qrBottom + gapPx
    val overlayLeftPx = (qrCenterX - overlayWidthPx / 2).coerceAtLeast(8)

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Delay slightly so the album burst leads the callout entry
        delay(180)
        appeared = true
    }

    val entryAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "entryAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.4f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "scale",
    )
    val pulse by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(300),
        label = "pulse",
    )

    Box(
        modifier = Modifier
            .offset { IntOffset(overlayLeftPx, overlayTopPx) }
            .width(OVERLAY_WIDTH_DP)
            .graphicsLayer {
                this.alpha = entryAlpha * externalAlpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, if (placeAbove) 1f else 0f)
            }
            .clickable(onClick = onTap)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = decadeColor,
                    spotColor = decadeColor,
                ),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xF21B1B1B),
            tonalElevation = 8.dp,
            border = when {
                playerPassed -> BorderStroke(2.dp, playerColor)
                isPlaying -> BorderStroke(2.dp, Color(0xFF1DB954))
                else -> BorderStroke(1.dp, decadeColor.copy(alpha = 0.5f))
            },
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(ALBUM_SIZE_DP)
                            .clip(RoundedCornerShape(12.dp))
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
                            ) { Text("🎵", fontSize = 42.sp) }
                        }
                        if (isPlaying) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f * pulse)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = pulse),
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    brush = Brush.horizontalGradient(
                                        listOf(decadeColor, decadeColor.copy(alpha = 0.8f)),
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = card.year.toString(),
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = card.artist,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = card.title,
                            color = Color(0xFFBBBBBB),
                            fontSize = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(playerColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = entry.player.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = entry.player.name,
                        color = Color(0xFFCCCCCC),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    when {
                        playerPassed -> Text(
                            text = "Helyes ✓",
                            color = playerColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        isPlaying -> Text(
                            text = "Most szól ▶",
                            color = Color(0xFF1DB954),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        else -> Text(
                            text = "Koppints lejátszáshoz",
                            color = Color(0xFF777777),
                            fontSize = 11.sp,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        )
                    }
                }
            }
        }
    }
}

private fun easeOutQuart(t: Float): Float {
    val u = 1f - t
    return 1f - u * u * u * u
}

private fun computeFadeAlpha(timeSince: Long): Float = when {
    timeSince < FADE_GRACE_MS -> 1f
    timeSince < FADE_GRACE_MS + FADE_DURATION_MS ->
        1f - (timeSince - FADE_GRACE_MS).toFloat() / FADE_DURATION_MS
    else -> 0f
}

private fun DrawScope.drawArrow(
    start: Offset,
    end: Offset,
    rectAHalfSize: Float,
    rectBHalfSize: Float,
    color: Color,
    strokeWidth: Float,
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = sqrt(dx * dx + dy * dy)
    if (len < 1f) return
    val pullStart = rectAHalfSize * 0.7f
    val pullEnd = rectBHalfSize * 0.9f
    val ux = dx / len
    val uy = dy / len
    val s = Offset(start.x + ux * pullStart, start.y + uy * pullStart)
    val e = Offset(end.x - ux * pullEnd, end.y - uy * pullEnd)
    drawLine(color, s, e, strokeWidth, cap = StrokeCap.Round)
    val angle = atan2(e.y - s.y, e.x - s.x)
    val headSize = 22f
    val headAngle = (Math.PI / 6).toFloat()
    val h1 = Offset(e.x - headSize * cos(angle - headAngle), e.y - headSize * sin(angle - headAngle))
    val h2 = Offset(e.x - headSize * cos(angle + headAngle), e.y - headSize * sin(angle + headAngle))
    drawLine(color, e, h1, strokeWidth, cap = StrokeCap.Round)
    drawLine(color, e, h2, strokeWidth, cap = StrokeCap.Round)
}

private fun lerpRect(a: Rect, b: Rect, t: Float): Rect = Rect(
    (a.left + (b.left - a.left) * t).toInt(),
    (a.top + (b.top - a.top) * t).toInt(),
    (a.right + (b.right - a.right) * t).toInt(),
    (a.bottom + (b.bottom - a.bottom) * t).toInt(),
)

/*private fun extractId(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return raw.substringAfterLast('/').substringBefore('?').trim().takeIf { it.isNotEmpty() }
}

 */
private fun extractId(raw: String?): String? = CardCode.normalize(raw)