package app.whoops.strap

/**
 * Vibration patterns. The strap bytes come from a table that was tested on a real WHOOP 5.0 / MG (research
 * P-04): 1 tap, 14 short, 47 normal, 52 four fast pulses, 152 a pause of about 240 ms. Effects with no pause
 * between them join into one long vibration. [phone] is the same rhythm in milliseconds (off, on, off, on…)
 * for the phone when the strap is not connected.
 */
enum class Buzz(val label: String, private val effects: IntArray, val phone: LongArray) {
    TAP("Tap", intArrayOf(1), longArrayOf(0, 40)),
    SHORT("Short", intArrayOf(14), longArrayOf(0, 150)),
    DOUBLE("Double", intArrayOf(47, 152, 47), longArrayOf(0, 300, 240, 300)),
    LONG("Long", intArrayOf(47, 47, 47), longArrayOf(0, 2000)),
    TRIPLE("Triple", intArrayOf(47, 152, 47, 152, 47), longArrayOf(0, 300, 240, 300, 240, 300)),
    ALARM("Alarm", intArrayOf(47, 47, 152, 52), longArrayOf(0, 1200, 240, 80, 60, 80, 60, 80, 60, 80));

    init {
        // The strap takes at most 8 effects of at most 251 each (research P-04).
        require(effects.size in 1..8 && effects.all { it in 1..251 })
    }

    /** The 12 argument bytes of command 19: revision 1, eight effect slots, effect loop u16 0, repeat 0. */
    fun args(): ByteArray = ByteArray(12).also { a ->
        a[0] = 1
        effects.forEachIndexed { i, e -> a[1 + i] = e.toByte() }
    }

    companion object {
        val starts = listOf(TAP, SHORT, DOUBLE)
        val ends = listOf(LONG, TRIPLE, ALARM)
    }
}
