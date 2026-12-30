package app.whoops

import app.whoops.strap.Candidate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CandidateTest {
    private fun device(address: String, name: String? = null, paired: Boolean = false, connected: Boolean = false, linked: Boolean = false) =
        Candidate(address, name, paired, connected, linked)

    private fun best(vararg all: Candidate) = Candidate.best(all.toList())?.address

    @Test
    fun aConnectedStrapThatIsNotPairedIsFound() {
        assertEquals("B", best(device("A", "Headphones", paired = true), device("B", "WHOOP 5A", connected = true)))
    }

    @Test
    fun theNameCanHoldTheOwner() {
        assertEquals("A", best(device("A", "Sam's Whoop", paired = true)))
    }

    @Test
    fun theConnectedStrapComesBeforeAnOldPairedOne() {
        assertEquals("B", best(device("A", "WHOOP 4C", paired = true), device("B", "WHOOP 5A", connected = true)))
    }

    @Test
    fun withNoConnectionTheLinkedStrapComesBeforeAnOldPairedOne() {
        assertEquals("B", best(device("A", "WHOOP 4C", paired = true), device("B", "WHOOP 5A", paired = true, linked = true)))
    }

    @Test
    fun aLinkedStrapComesBeforeAnUnknownConnectedDevice() {
        assertEquals("B", best(device("A", "Watch", paired = true, connected = true), device("B", "Gym", paired = true, linked = true)))
    }

    @Test
    fun aConnectedDeviceWithNoNameIsTriedLast() {
        assertEquals("B", best(device("A", connected = true), device("B", "WHOOP 5A", connected = true)))
        assertEquals("A", best(device("A", connected = true)))
    }

    @Test
    fun aPairedDeviceWithAnotherNameIsNotTriedWhenItIsNotConnected() {
        assertNull(best(device("A", "Headphones", paired = true)))
    }
}
