package com.example.hitsterclone.data

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = false)
data class Card(
    val id: String,
    val spotify_uri: String,
    val year: Int,
    val artist: String,
    val title: String,
    val album_image_url: String? = null,
)
