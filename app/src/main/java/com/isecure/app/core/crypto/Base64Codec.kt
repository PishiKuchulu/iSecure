package com.isecure.app.core.crypto

/**
 * Pure Kotlin RFC 4648 standard Base64 encoder/decoder.
 *
 * Used instead of `java.util.Base64` (API 26+) and `android.util.Base64`
 * so the crypto layer works cleanly on Android API 23-25 AND inside pure
 * JVM unit tests with zero platform dependencies.
 */
object Base64Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val ENCODE_TABLE = ALPHABET.toCharArray()
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) {
            this[ALPHABET[i].code] = i
        }
    }

    fun encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(ENCODE_TABLE[(triple ushr 18) and 0x3F])
            out.append(ENCODE_TABLE[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) ENCODE_TABLE[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) ENCODE_TABLE[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    /**
     * Decodes standard Base64, ignoring ASCII whitespace (` `, `\t`, `\r`, `\n`).
     * Throws [IllegalArgumentException] on malformed characters or invalid length.
     */
    fun decode(input: String): ByteArray {
        val clean = buildString(input.length) {
            for (ch in input) {
                if (ch != ' ' && ch != '\t' && ch != '\r' && ch != '\n') {
                    append(ch)
                }
            }
        }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length: ${clean.length}" }

        var padding = 0
        if (clean.endsWith("==")) padding = 2
        else if (clean.endsWith("=")) padding = 1

        val outLen = (clean.length / 4) * 3 - padding
        val out = ByteArray(outLen)
        var outIndex = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val ch2 = clean[i + 2]
            val ch3 = clean[i + 3]

            val isEndGroup = i + 4 == clean.length
            val c2 = if (ch2 == '=') {
                require(isEndGroup && ch3 == '=') { "Unexpected '=' padding in Base64 input" }
                0
            } else {
                decodeChar(ch2)
            }
            val c3 = if (ch3 == '=') {
                require(isEndGroup) { "Unexpected '=' padding in Base64 input" }
                0
            } else {
                decodeChar(ch3)
            }

            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIndex++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIndex < outLen) {
                out[outIndex++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (outIndex < outLen) {
                out[outIndex++] = (triple and 0xFF).toByte()
            }
            i += 4
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        require(code in 0..127) { "Invalid Base64 character: '$ch'" }
        val value = DECODE_TABLE[code]
        require(value >= 0) { "Invalid Base64 character: '$ch'" }
        return value
    }
}
