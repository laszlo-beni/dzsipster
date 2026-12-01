package com.example.hitsterclone.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Player(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val score: Int = 0,
    /** Index into PlayerColors.palette for this player's accent color. */
    val colorIndex: Int = 0,
)

class PlayerStore(context: Context) {
    private val prefs = context.getSharedPreferences("dzsipster_players", Context.MODE_PRIVATE)

    fun load(): List<Player> {
        val json = prefs.getString("list", null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Player(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    score = obj.optInt("score", 0),
                    // Default to position-based color so old saves migrate cleanly
                    colorIndex = obj.optInt("color_index", i),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(players: List<Player>) {
        val arr = JSONArray()
        players.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("score", p.score)
                put("color_index", p.colorIndex)
            })
        }
        prefs.edit().putString("list", arr.toString()).apply()
    }
}
