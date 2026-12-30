package app.whoops.strap

/**
 * A Bluetooth device that can be the strap (DESIGN §3). [paired]: it is in the paired list of Android.
 * [connected]: an app on this phone has a connection to it now. [linked]: the user linked it to Whoops, so it was
 * ready before.
 */
data class Candidate(
    val address: String,
    val name: String?,
    val paired: Boolean,
    val connected: Boolean,
    val linked: Boolean,
) {
    /** The strap names itself "WHOOP …" or "<owner>'s WHOOP" (research P-01). */
    val named: Boolean get() = name?.contains("WHOOP", ignoreCase = true) == true

    /** Lower is better. Null: Whoops does not try this device. */
    private val rank: Int?
        get() = when {
            connected && linked -> 0
            connected && named -> 1
            linked -> 2
            // A strap with another name, or a name that Android does not know yet. The services decide.
            connected -> 3
            named -> 4
            else -> null
        }

    companion object {
        fun best(all: List<Candidate>): Candidate? =
            all.filter { it.rank != null }.minWithOrNull(compareBy({ it.rank }, { it.address }))
    }
}
