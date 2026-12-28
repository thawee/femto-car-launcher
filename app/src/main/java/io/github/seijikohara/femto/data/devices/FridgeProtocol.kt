package io.github.seijikohara.femto.data.devices

/** What the fridge reports, with its temperatures turned into °C whatever it displays. */
internal data class FridgeReading(
    val on: Boolean,
    val eco: Boolean,
    val targetC: Double,
    val currentC: Double,
    val volts: Double,
) : DeviceReply

private const val HEAD = 0xFE
private const val STATE_REPLY = 1

// The command, 18 bytes of data and a 16-bit sum.
private const val SHORTEST_REST = 21

/** Asks for the state. The fridge's other commands change settings, so they are not in the app. */
internal fun fridgeQuery(): ByteArray = byteArrayOf(HEAD.toByte(), HEAD.toByte(), 3, 1, 2, 0)

/**
 * Return the state in the first complete reply in [bytes], or null. A reply is `FE FE`, the length of the rest, the
 * command, the data and a 16-bit sum of everything before it. The layout is the one of
 * github.com/klightspeed/BrassMonkeyFridgeMonitor.
 */
internal fun fridgeReadingOrNull(bytes: ByteArray): FridgeReading? =
    (0..bytes.size - 3).firstNotNullOfOrNull { start -> bytes.readingAtOrNull(start) }

private fun ByteArray.readingAtOrNull(start: Int): FridgeReading? {
    val end = start + 3 + u8(start + 2)
    val whole =
        u8(start) == HEAD &&
            u8(start + 1) == HEAD &&
            end <= size &&
            u8(start + 2) >= SHORTEST_REST &&
            u8(start + 3) == STATE_REPLY &&
            (start until end - 2).sumOf(::u8) and 0xFFFF == (u8(end - 2) shl 8 or u8(end - 1))
    if (!whole) return null
    val data = start + 4
    val fahrenheit = u8(data + 9) == 1

    fun celsius(at: Int) = this[at].toInt().let { if (fahrenheit) (it - 32) * 5 / 9.0 else it.toDouble() }
    return FridgeReading(
        on = u8(data + 1) == 1,
        eco = u8(data + 2) == 1,
        targetC = celsius(data + 4),
        currentC = celsius(data + 14),
        volts = u8(data + 16) + u8(data + 17) / 10.0,
    )
}
