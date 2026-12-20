package id.polinema.lms.core.model

/** Satu pengingat deadline: [offsetMinutes] sebelum deadline, aktif bila [enabled] dicentang. */
data class ReminderRule(val offsetMinutes: Int, val enabled: Boolean)

object ReminderRules {
    /** Batas jumlah pengingat per pengguna. */
    const val MAX_COUNT = 10

    /** Jarak terjauh yang bisa dipilih: 30 hari sebelum deadline. */
    const val MAX_OFFSET_MINUTES = 30 * 24 * 60

    /** Bawaan: hanya 24 jam sebelum deadline yang dicentang; 6 jam & 1 jam tersedia sebagai pilihan. */
    val DEFAULT: List<ReminderRule> = listOf(
        ReminderRule(24 * 60, enabled = true),
        ReminderRule(6 * 60, enabled = false),
        ReminderRule(60, enabled = false),
    )

    fun enabledOffsets(rules: List<ReminderRule>): Set<Int> =
        rules.filter { it.enabled }.map { it.offsetMinutes }.toSet()

    /** Buang duplikat & nilai tidak valid, urutkan dari yang terjauh, dan batasi [MAX_COUNT]. */
    fun normalize(rules: List<ReminderRule>): List<ReminderRule> = rules
        .filter { it.offsetMinutes in 1..MAX_OFFSET_MINUTES }
        .distinctBy { it.offsetMinutes }
        .sortedByDescending { it.offsetMinutes }
        .take(MAX_COUNT)

    fun encode(rules: List<ReminderRule>): String =
        rules.joinToString(",") { "${it.offsetMinutes}:${if (it.enabled) 1 else 0}" }

    fun decode(raw: String): List<ReminderRule> = normalize(
        raw.split(",").mapNotNull { part ->
            val bits = part.trim().split(":")
            val minutes = bits.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            ReminderRule(minutes, enabled = bits.getOrNull(1) != "0")
        },
    )

    /** Migrasi dari format lama (set jam yang dicentang) tanpa mengubah pilihan pengguna. */
    fun fromLegacyHours(hours: Set<Int>): List<ReminderRule> {
        val checked = hours.filter { it > 0 }.map { it * 60 }.toSet()
        val presets = DEFAULT.map { it.copy(enabled = it.offsetMinutes in checked) }
        return normalize(presets + checked.map { ReminderRule(it, enabled = true) })
    }

    /** "2 hari", "24 jam", "1 jam 30 menit", "15 menit". Di bawah 2 hari ditulis dalam jam. */
    fun durationLabel(offsetMinutes: Int): String {
        val days = if (offsetMinutes >= 2 * 24 * 60) offsetMinutes / (24 * 60) else 0
        val hours = (offsetMinutes - days * 24 * 60) / 60
        val minutes = offsetMinutes % 60
        return listOfNotNull(
            days.takeIf { it > 0 }?.let { "$it hari" },
            hours.takeIf { it > 0 }?.let { "$it jam" },
            minutes.takeIf { it > 0 }?.let { "$it menit" },
        ).joinToString(" ").ifEmpty { "0 menit" }
    }
}
