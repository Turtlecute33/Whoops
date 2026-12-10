package app.whoops.strap

import java.util.zip.CRC32

/**
 * The frame of the WHOOP 5.0 and MG ("format 1", DESIGN §4, research P-02). Offsets are from the start of
 * the frame. Numbers are little-endian.
 *
 * ```
 * 0      0xAA
 * 1      format 0x01
 * 2..3   declared length = frame size − 8
 * 4..5   header bytes (requests: 00 01)
 * 6..7   CRC-16/Modbus of bytes 0..5
 * 8..    body: packet type, sequence, command or event, data; zero padded to a multiple of 4
 * end−4  CRC-32 (zlib) of the padded body
 * ```
 */
object Frame {
    const val COMMAND = 0x23 // Packet type 35: app to strap.
    const val EVENT = 0x30 // Packet type 48: strap event.
    const val HELLO = 0x91 // Command 145, GET_HELLO.
    const val HAPTICS = 0x13 // Command 19, RUN_HAPTIC_PATTERN_MAVERICK.
    const val DOUBLE_TAP = 14 // Event 14.
    const val ALARM_STRAP = 57 // Event 57: an alarm that the strap keeps started to ring.
    const val ALARM_APP = 58 // Event 58: an alarm that the WHOOP app sent started to ring.

    private const val SOF = 0xAA
    private const val HEADER = 8
    private const val MIN_SIZE = 16

    /** A command frame. The body is the packet type, [seq], [cmd] and [args], zero padded. */
    fun command(seq: Int, cmd: Int, args: ByteArray): ByteArray {
        val padded = (3 + args.size + 3) / 4 * 4
        val out = ByteArray(HEADER + padded + 4)
        out[0] = SOF.toByte()
        out[1] = 1
        putU16(out, 2, padded + 4)
        out[4] = 0
        out[5] = 1
        putU16(out, 6, crc16(out, 0, 6))
        out[8] = COMMAND.toByte()
        out[9] = seq.toByte()
        out[10] = cmd.toByte()
        args.copyInto(out, 11)
        putU32(out, HEADER + padded, crc32(out, HEADER, padded))
        return out
    }

    /** The client hello, revision 1. The strap expects it on each new connection (research P-05). */
    fun hello(seq: Int): ByteArray = command(seq, HELLO, byteArrayOf(1))

    fun haptics(seq: Int, buzz: Buzz): ByteArray = command(seq, HAPTICS, buzz.args())

    /**
     * True for a complete format-1 frame with correct sizes and checksums (research P-02). The padding is not
     * checked: the two checksums protect the frame, and a body of another length must not drop a double tap.
     */
    fun valid(f: ByteArray): Boolean {
        if (f.size < MIN_SIZE || u8(f, 0) != SOF || u8(f, 1) != 1) return false
        val declared = u16(f, 2)
        if (declared + HEADER != f.size) return false
        if (crc16(f, 0, 6) != u16(f, 6)) return false
        return crc32(f, HEADER, f.size - HEADER - 4) == u32(f, f.size - 4)
    }

    /** The event number of a valid frame, or -1 when it is not an event (research P-06). */
    fun event(f: ByteArray): Int = if (u8(f, 8) == EVENT) u8(f, 10) else -1

    /**
     * The strap time of an event, or null for a short frame with no time (research P-06): Unix seconds at 12,
     * the fraction (u16) at 16. The CRC-32 at the end is not data.
     */
    fun eventTime(f: ByteArray): EventTime? {
        val end = f.size - 4
        if (end < 16) return null
        return EventTime(u32(f, 12), if (end >= 18) u16(f, 16) else 0)
    }

    fun crc16(b: ByteArray, from: Int, len: Int): Int {
        var crc = 0xFFFF
        for (i in from until from + len) {
            crc = crc xor (b[i].toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        }
        return crc
    }

    fun crc32(b: ByteArray, from: Int, len: Int): Long = CRC32().apply { update(b, from, len) }.value

    fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

    fun u16(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8)

    fun u32(b: ByteArray, i: Int): Long = (u16(b, i).toLong()) or (u16(b, i + 2).toLong() shl 16)

    private fun putU16(b: ByteArray, i: Int, v: Int) {
        b[i] = v.toByte()
        b[i + 1] = (v ushr 8).toByte()
    }

    private fun putU32(b: ByteArray, i: Int, v: Long) {
        putU16(b, i, (v and 0xFFFF).toInt())
        putU16(b, i + 2, ((v ushr 16) and 0xFFFF).toInt())
    }
}

/** The strap clock at an event: Unix seconds and a 1/32768 s fraction. */
data class EventTime(val seconds: Long, val fraction: Int)

/**
 * Joins notification chunks into frames. A frame can come in more than one notification when the link MTU is
 * small (research P-03). The header CRC finds the start of a frame again after lost or wrong bytes.
 */
class Assembler {
    private var buf = ByteArray(0)

    fun feed(chunk: ByteArray): List<ByteArray> {
        if (buf.size + chunk.size > MAX) buf = ByteArray(0)
        buf += chunk
        val out = ArrayList<ByteArray>(1)
        while (true) {
            val start = (0 until buf.size).firstOrNull { Frame.u8(buf, it) == 0xAA } ?: run {
                buf = ByteArray(0)
                return out
            }
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < 8) return out
            val total = Frame.u16(buf, 2) + 8
            if (Frame.u8(buf, 1) != 1 || Frame.crc16(buf, 0, 6) != Frame.u16(buf, 6) || total !in 16..MAX) {
                buf = buf.copyOfRange(1, buf.size)
                continue
            }
            if (buf.size < total) return out
            val frame = buf.copyOfRange(0, total)
            if (Frame.valid(frame)) {
                out += frame
                buf = buf.copyOfRange(total, buf.size)
            } else {
                buf = buf.copyOfRange(1, buf.size)
            }
        }
    }

    fun clear() {
        buf = ByteArray(0)
    }

    private companion object {
        // Events are small. History records (up to about 2 kB) do not come on the events channel.
        const val MAX = 4096
    }
}
