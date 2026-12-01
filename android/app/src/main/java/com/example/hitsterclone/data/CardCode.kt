package com.example.hitsterclone.data

/**
 * Turns whatever a QR code contains into the card id the server knows.
 *
 *  - Our own cards:        "a7k2p9"                          -> "a7k2p9"
 *  - Our own (URL form):   "https://host/c/a7k2p9"           -> "a7k2p9"
 *  - Original Hitster:     "http://www.hitstergame.com/pl/aaae0001/00119"
 *                                                            -> "aaae0001-00119"
 *
 * For original cards the first path segment is the language and is dropped,
 * because the same physical card scans identically whatever the language is
 * and the set code + card number already identify it.
 */
object CardCode {

    private const val HITSTER_HOST = "hitstergame.com"

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = raw.trim()

        val hostIdx = text.lowercase().indexOf(HITSTER_HOST)
        if (hostIdx >= 0) {
            val path = text
                .substring(hostIdx + HITSTER_HOST.length)
                .substringBefore('?')
                .substringBefore('#')
            val segments = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }
            if (segments.size < 2) return null          // language only, no card
            return segments.drop(1).joinToString("-").lowercase().takeIf { it.isNotEmpty() }
        }

        // Our own cards: bare id, or URL whose last segment is the id.
        return text.substringAfterLast('/').substringBefore('?').trim().takeIf { it.isNotEmpty() }
    }
}
