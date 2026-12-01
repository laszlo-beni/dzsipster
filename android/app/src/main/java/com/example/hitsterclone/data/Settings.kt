package com.example.hitsterclone.data

import android.content.Context
import androidx.compose.ui.graphics.Color

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("dzsipster_settings", Context.MODE_PRIVATE)

    var winTarget: Int
        get() = prefs.getInt("win_target", 5).coerceIn(1, 20)
        set(value) {
            prefs.edit().putInt("win_target", value.coerceIn(1, 20)).apply()
        }

    var cardsPerPlayer: Int
        get() = prefs.getInt("cards_per_player", 5).coerceIn(1, 15)
        set(value) {
            prefs.edit().putInt("cards_per_player", value.coerceIn(1, 15)).apply()
        }
}

object PlayerColors {
    val palette: List<Color> = listOf(
        Color(0xFF1DB954), // Spotify green
        Color(0xFFE91E63), // pink/red
        Color(0xFF2196F3), // blue
        Color(0xFFFF9800), // orange
        Color(0xFF9C27B0), // purple
        Color(0xFF009688), // teal
        Color(0xFFFFC107), // amber
        Color(0xFF8BC34A), // light green
    )
    fun colorFor(index: Int): Color = palette[((index % palette.size) + palette.size) % palette.size]
}

object DecadeColors {
    fun forYear(year: Int): Color = when (val decade = (year / 10) * 10) {
        in 0..1959 -> Color(0xFF8D6E63)
        1960 -> Color(0xFFFFB300)
        1970 -> Color(0xFFFF6F00)
        1980 -> Color(0xFFD81B60)
        1990 -> Color(0xFF1E88E5)
        2000 -> Color(0xFF00897B)
        2010 -> Color(0xFF8E24AA)
        2020 -> Color(0xFFEC407A)
        else -> Color(0xFF1DB954)
    }
}
