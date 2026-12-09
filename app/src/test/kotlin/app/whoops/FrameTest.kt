package app.whoops

import app.whoops.strap.Assembler
import app.whoops.strap.Buzz
import app.whoops.strap.EventTime
import app.whoops.strap.Frame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrameTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** A strap frame (header bytes 01 00) around [body], with zero padding to a multiple of 4 when [pad] is set. */
    private fun strapFrame(body: ByteArray, pad: Boolean = true): ByteArray {
        val padded = if (pad) body.copyOf((body.size + 3) / 4 * 4) else body
        val f = ByteArray(8 + padded.size + 4)
        f[0] = 0xAA.toByte(); f[1] = 1
        val declared = padded.size + 4
        f[2] = declared.toByte(); f[3] = (declared shr 8).toByte()
        f[4] = 1; f[5] = 0
        val h = Frame.crc16(f, 0, 6)
        f[6] = h.toByte(); f[7] = (h shr 8).toByte()
        padded.copyInto(f, 8)
        val c = Frame.crc32(f, 8, padded.size)
        for (i in 0..3) f[f.size - 4 + i] = (c ushr (8 * i)).toByte()
        return f
    }

    private fun event(number: Int, seconds: Long, fraction: Int = 0): ByteArray {
        val b = ByteArray(12)
        b[0] = 48; b[1] = 7; b[2] = number.toByte(); b[3] = 0
        for (i in 0..3) b[4 + i] = (seconds ushr (8 * i)).toByte()
        b[8] = fraction.toByte(); b[9] = (fraction shr 8).toByte()
        return strapFrame(b)
    }

    @Test
    fun helloMatchesThePublishedFrame() {
        // The client hello with sequence 1, as published by three independent projects (research P-05).
        assertEquals("AA0108000001E67123019101363E5C8D", hex(Frame.hello(1)))
    }

    @Test
    fun hapticFrameMatchesAGoldenValue() {
        // Golden value of another implementation (research P-04): effects 47, 152, sequence 2.
        val args = ByteArray(12).also { it[0] = 1; it[1] = 47; it[2] = 152.toByte() }
        assertEquals("AA0114000001E1E1230213012F9800000000000000000000E1A1FEB4", hex(Frame.command(2, Frame.HAPTICS, args)))
    }

    @Test
    fun everyBuzzMakesAValidFrame() {
        for (b in Buzz.entries) {
            val f = Frame.haptics(9, b)
            assertEquals(28, f.size)
            assertTrue(Frame.valid(f), b.name)
            assertEquals(Frame.HAPTICS, f[10].toInt())
            assertEquals(1, f[11].toInt())
        }
    }

    @Test
    fun validRefusesDamage() {
        val f = Frame.hello(1)
        assertTrue(Frame.valid(f))
        for (i in f.indices) {
            val bad = f.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            assertFalse(Frame.valid(bad), "byte $i")
        }
        assertFalse(Frame.valid(f.copyOf(15)))
        assertFalse(Frame.valid(f + byteArrayOf(0)))
    }

    @Test
    fun readsADoubleTapEvent() {
        val f = event(14, 1_790_000_000, 1234)
        assertTrue(Frame.valid(f))
        assertEquals(Frame.DOUBLE_TAP, Frame.event(f))
        assertEquals(EventTime(1_790_000_000, 1234), Frame.eventTime(f))
    }

    @Test
    fun readsAnEventWithNoPadding() {
        // Type, sequence, event, one byte, the time and the fraction: 10 bytes, not a multiple of 4.
        val body = byteArrayOf(48, 7, 14, 0, 0, 0, 0, 0, 0x34, 0x12)
        for (i in 0..3) body[4 + i] = (1_790_000_000L ushr (8 * i)).toByte()
        val f = strapFrame(body, pad = false)
        assertEquals(22, f.size)
        assertTrue(Frame.valid(f))
        assertEquals(listOf(Frame.DOUBLE_TAP), Assembler().feed(f).map(Frame::event))
        assertEquals(EventTime(1_790_000_000, 0x1234), Frame.eventTime(f))
    }

    @Test
    fun shortEventHasNoTime() {
        val f = strapFrame(byteArrayOf(48, 1, 14, 1))
        assertEquals(16, f.size)
        assertEquals(Frame.DOUBLE_TAP, Frame.event(f))
        assertNull(Frame.eventTime(f))
    }

    @Test
    fun otherPacketsAreNotEvents() {
        assertEquals(-1, Frame.event(Frame.hello(1)))
        assertEquals(-1, Frame.event(strapFrame(byteArrayOf(36, 1, 14, 1, 1))))
    }

    @Test
    fun assemblerJoinsChunks() {
        val f = event(14, 1_790_000_000)
        val a = Assembler()
        assertTrue(a.feed(f.copyOfRange(0, 5)).isEmpty())
        assertTrue(a.feed(f.copyOfRange(5, 20)).isEmpty())
        val out = a.feed(f.copyOfRange(20, f.size))
        assertEquals(1, out.size)
        assertEquals(hex(f), hex(out[0]))
    }

    @Test
    fun assemblerSkipsJunkAndReadsTwoFrames() {
        val one = event(14, 1_790_000_000)
        val two = event(9, 1_790_000_005)
        // Junk with a false start byte before the frames.
        val out = Assembler().feed(bytes("00AA0155") + one + two)
        assertEquals(listOf(14, 9), out.map(Frame::event))
    }

    @Test
    fun assemblerDropsADamagedFrameAndRecovers() {
        val bad = event(14, 1_790_000_000).also { it[12] = (it[12].toInt() xor 0xFF).toByte() }
        val good = event(14, 1_790_000_009)
        val out = Assembler().feed(bad + good)
        assertEquals(1, out.size)
        assertEquals(1_790_000_009, Frame.eventTime(out[0])?.seconds)
    }
}
