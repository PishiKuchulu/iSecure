package com.isecure.app.core.logic

import com.isecure.app.core.model.EntryType
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.core.model.VaultPayload
import java.net.URI
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import kotlin.math.ln
import kotlin.math.roundToInt

interface RandomSource {
    fun nextBytes(count: Int): ByteArray
}

class SecureRandomSource : RandomSource {
    private val random = SecureRandom()
    override fun nextBytes(count: Int): ByteArray = ByteArray(count).also { random.nextBytes(it) }
}

/**
 * Pure vault logic ported 1:1 from `src/utils.ts` and verified against
 * TypeScript reference values.
 */
object VaultLogic {
    const val MIN_MASTER_PASSWORD_LENGTH = 12
    const val TRASH_RETENTION_DAYS = 30L
    const val OLD_PASSWORD_DAYS = 90L

    /** Uniform integer in `[0, max)` using rejection sampling over 32-bit draws. */
    fun secureRandomInt(random: RandomSource, max: Int): Int {
        require(max > 0) { "max must be a positive integer" }
        val range = 4_294_967_296L
        val limit = (range / max) * max
        while (true) {
            val bytes = random.nextBytes(4)
            val value = ((bytes[0].toLong() and 0xFF) shl 24) or
                ((bytes[1].toLong() and 0xFF) shl 16) or
                ((bytes[2].toLong() and 0xFF) shl 8) or
                (bytes[3].toLong() and 0xFF)
            if (value < limit) {
                return (value % max).toInt()
            }
        }
    }

    /** Generates `"prefix-<uuid-v4>"`. */
    fun generateSecureId(random: RandomSource, prefix: String = "item"): String {
        val bytes = random.nextBytes(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = buildString(32) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append("0123456789abcdef"[v ushr 4])
                append("0123456789abcdef"[v and 0x0F])
            }
        }
        return buildString(prefix.length + 37) {
            append(prefix).append('-')
            append(hex, 0, 8).append('-')
            append(hex, 8, 12).append('-')
            append(hex, 12, 16).append('-')
            append(hex, 16, 20).append('-')
            append(hex, 20, 32)
        }
    }

    /** Unicode code points (surrogate pairs counted once), matching JS `Array.from`. */
    fun codePoints(s: String): List<Int> {
        val result = ArrayList<Int>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                result.add(0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00))
                i += 2
            } else {
                result.add(c.code)
                i++
            }
        }
        return result
    }

    /** Repetition-aware entropy in bits — exact match to `src/utils.ts`. */
    fun calculateEntropy(secret: String): Int {
        if (secret.isEmpty()) return 0
        val chars = codePoints(secret)
        val length = chars.size
        if (length == 0) return 0

        var poolSize = 0
        if (secret.any { it in 'a'..'z' }) poolSize += 26
        if (secret.any { it in 'A'..'Z' }) poolSize += 26
        if (secret.any { it in '0'..'9' }) poolSize += 10
        if (secret.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in '0'..'9' }) poolSize += 33
        if (poolSize == 0) return 0

        val uniqueRatio = chars.toSet().size.toDouble() / length
        val effectiveLength = length * (0.25 + 0.75 * uniqueRatio)
        return (effectiveLength * (ln(poolSize.toDouble()) / ln(2.0))).roundToInt()
    }

    enum class PasswordStrength { WEAK, FAIR, GOOD, EXCELLENT }

    fun passwordStrength(secret: String): PasswordStrength {
        val length = codePoints(secret).size
        val entropy = calculateEntropy(secret)
        return when {
            entropy < 40 || length < 8 -> PasswordStrength.WEAK
            entropy < 60 || length < 12 -> PasswordStrength.FAIR
            entropy < 80 || length < 16 -> PasswordStrength.GOOD
            else -> PasswordStrength.EXCELLENT
        }
    }

    data class AuditResult(
        val weakIds: List<String>,
        val reusedIds: List<String>,
        val oldIds: List<String>,
        val score: Int,
    )

    fun auditVault(entries: List<VaultEntry>, now: Instant = Instant.now()): AuditResult {
        val active = entries.filter { !it.isTrash }

        val weakIds = ArrayList<String>()
        for (entry in active) {
            val pwd = entry.password.orEmpty()
            if (pwd.isEmpty() || entry.entryType == EntryType.NOTE.wireValue) continue
            if (passwordStrength(pwd) == PasswordStrength.WEAK) {
                weakIds.add(entry.id)
            }
        }

        // Map (P-01 safe): passwords like "__proto__" or "constructor" are ordinary keys.
        val counts = LinkedHashMap<String, MutableList<String>>()
        for (entry in active) {
            val pwd = entry.password.orEmpty()
            if (pwd.isNotEmpty() && entry.entryType != EntryType.NOTE.wireValue) {
                counts.getOrPut(pwd) { ArrayList() }.add(entry.id)
            }
        }
        val reusedIds = ArrayList<String>()
        for (ids in counts.values) {
            if (ids.size > 1) reusedIds.addAll(ids)
        }

        val ninetyDaysAgo = now.minus(Duration.ofDays(OLD_PASSWORD_DAYS))
        val oldIds = ArrayList<String>()
        for (entry in active) {
            val modInstant = parseInstantOrNull(entry.modifiedDate)
            if (modInstant != null && modInstant.isBefore(ninetyDaysAgo)) {
                oldIds.add(entry.id)
            }
        }

        if (active.isEmpty()) {
            return AuditResult(weakIds, emptyList(), oldIds, 100)
        }
        val uniqueReused = reusedIds.distinct()
        var score = 100
        score -= weakIds.size * 20
        score -= uniqueReused.size * 10
        score -= oldIds.size * 5
        return AuditResult(weakIds, uniqueReused, oldIds, score.coerceIn(15, 100))
    }

    data class MasterPasswordCheck(
        val length: Int,
        val hasMinLength: Boolean,
        val hasUpper: Boolean,
        val hasLower: Boolean,
        val hasNumber: Boolean,
        val hasSymbol: Boolean,
        val entropy: Int,
    )

    fun validateMasterPassword(secret: String): MasterPasswordCheck {
        val length = codePoints(secret).size
        return MasterPasswordCheck(
            length = length,
            hasMinLength = length >= MIN_MASTER_PASSWORD_LENGTH,
            hasUpper = secret.any { it in 'A'..'Z' },
            hasLower = secret.any { it in 'a'..'z' },
            hasNumber = secret.any { it in '0'..'9' },
            hasSymbol = secret.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in '0'..'9' },
            entropy = calculateEntropy(secret),
        )
    }

    /** Allows only valid `http://` or `https://` URLs with a non-empty host. */
    fun safeExternalUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            if ((scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()) {
                uri.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseInstantOrNull(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return try {
            Instant.parse(raw.trim())
        } catch (_: Exception) {
            null
        }
    }

    fun purgeExpiredTrash(
        entries: List<VaultEntry>,
        now: Instant = Instant.now(),
        retentionDays: Long = TRASH_RETENTION_DAYS,
    ): List<VaultEntry> {
        val cutoff = now.minus(Duration.ofDays(retentionDays))
        return entries.filter { entry ->
            if (!entry.isTrash) return@filter true
            val deleted = parseInstantOrNull(entry.deletedAt) ?: return@filter true
            deleted.isAfter(cutoff)
        }
    }

    /**
     * Merges an imported backup payload into the current vault:
     * - Per entry ID, the entry with the newer parsed [Instant] wins (falling back gracefully).
     * - Categories are unioned case-insensitively.
     * - Expired trashed items (>30 days) are purged after merge.
     */
    fun mergePayloads(
        existingEntries: List<VaultEntry>,
        existingCategories: List<String>,
        incoming: VaultPayload,
        now: Instant = Instant.now(),
    ): Pair<List<VaultEntry>, List<String>> {
        val merged = LinkedHashMap<String, VaultEntry>(existingEntries.size + incoming.entries.size)
        for (entry in existingEntries) {
            merged[entry.id] = entry
        }
        for (candidate in incoming.entries) {
            val existing = merged[candidate.id]
            if (existing == null) {
                merged[candidate.id] = candidate
            } else {
                val incTime = parseInstantOrNull(candidate.modifiedDate)
                val extTime = parseInstantOrNull(existing.modifiedDate)
                if (incTime != null && (extTime == null || !incTime.isBefore(extTime))) {
                    merged[candidate.id] = candidate
                }
            }
        }
        val sorted = purgeExpiredTrash(merged.values.toList(), now)
            .sortedByDescending { parseInstantOrNull(it.modifiedDate) ?: Instant.EPOCH }

        val mergedCategories = existingCategories.toMutableList()
        for (cat in incoming.customCategories) {
            val trimmed = cat.trim()
            if (trimmed.isNotEmpty() && mergedCategories.none { it.equals(trimmed, ignoreCase = true) }) {
                mergedCategories.add(trimmed)
            }
        }
        return sorted to mergedCategories
    }
}
