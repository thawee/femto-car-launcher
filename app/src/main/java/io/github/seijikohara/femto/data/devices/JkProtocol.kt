package io.github.seijikohara.femto.data.devices

import kotlin.math.abs

/**
 * The JK (Jikong) battery board's Bluetooth messages. The offsets, scales and fault bits follow the esphome-jk-bms
 * project (Apache-2.0, github.com/syssi/esphome-jk-bms), whose recorded messages the tests use. Only the two read
 * requests below are ever sent, so nothing here can change a board's settings or switch it.
 */
internal enum class JkRequest(
    val code: Int,
) {
    STATUS(0x96),

    /** Some boards give no status before they are asked about themselves. The answer is not read. */
    ABOUT(0x97),
}

private val RequestStart = byteArrayOf(0xAA.toByte(), 0x55, 0x90.toByte(), 0xEB.toByte())
private val ReplyStart = byteArrayOf(0x55, 0xAA.toByte(), 0xEB.toByte(), 0x90.toByte())
private const val REQUEST_SIZE = 20
private const val REPLY_SIZE = 300
private const val STATUS_REPLY = 0x02

// How far the cells may add up to other than the board's total.
private const val MATCH = 0.03

private fun ByteArray.sum(count: Int): Byte = (0 until count).sumOf { u8(it) }.toByte()

internal fun JkRequest.bytes(): ByteArray =
    RequestStart.copyOf(REQUEST_SIZE).also {
        it[4] = code.toByte()
        it[REQUEST_SIZE - 1] = it.sum(REQUEST_SIZE - 1)
    }

/** What a device reported in one reply. */
internal sealed interface DeviceReply

internal data class JkStatus(
    val cellsMv: List<Int>,
    val voltageMv: Long,
    /** Positive while charging, negative while in use. */
    val currentMa: Int,
    val chargePercent: Int,
    val remainingMah: Long,
    val fullMah: Long,
    val cycles: Long,
    val temperaturesC: List<Double>,
    /** Why the board has cut the power or is about to, or null. */
    val fault: CampBatteryWarning?,
) : DeviceReply {
    val cellGapMv: Int get() = cellsMv.max() - cellsMv.min()
    val powerWatts: Double get() = voltageMv / 1000.0 * currentMa / 1000.0
    val hottestC: Double? get() = temperaturesC.maxOrNull()
}

// Notes such as "fully charged" or a sensor that is not fitted are left out: the board goes on working.
private val Faults =
    mapOf(
        1 to CampBatteryWarning.HOT,
        5 to CampBatteryWarning.HIGH_VOLTAGE,
        6 to CampBatteryWarning.OVERLOAD,
        7 to CampBatteryWarning.OVERLOAD,
        8 to CampBatteryWarning.HOT,
        9 to CampBatteryWarning.COLD,
        11 to CampBatteryWarning.LOW_VOLTAGE,
        12 to CampBatteryWarning.LOW_VOLTAGE,
        13 to CampBatteryWarning.OVERLOAD,
        14 to CampBatteryWarning.OVERLOAD,
        15 to CampBatteryWarning.HOT,
        16 to CampBatteryWarning.FAULT,
        17 to CampBatteryWarning.FAULT,
        21 to CampBatteryWarning.HOT,
    )

/** Joins the small Bluetooth pieces into whole replies and drops anything damaged. */
internal class JkReader {
    private var held = ByteArray(0)

    /** Return the statuses [piece] completed; throw for a status in a layout this app does not know. */
    fun add(piece: ByteArray): List<JkStatus> {
        held += piece
        return buildList {
            while (true) {
                val start = held.indexOf(ReplyStart)
                if (start < 0) {
                    // The start itself can be split between two pieces.
                    held = held.takeLast(ReplyStart.size - 1).toByteArray()
                    break
                }
                held = held.copyOfRange(start, held.size)
                if (held.size < REPLY_SIZE) break
                val whole = held.sum(REPLY_SIZE - 1) == held[REPLY_SIZE - 1]
                if (whole && held.u8(4) == STATUS_REPLY) {
                    add(statusOrNull(held) ?: throw DeviceException(DeviceProblem.UNSUPPORTED))
                }
                // After a damaged reply the next one may start inside the bytes already held.
                held = held.copyOfRange(if (whole) REPLY_SIZE else ReplyStart.size, held.size)
            }
        }
    }
}

private fun ByteArray.indexOf(part: ByteArray): Int =
    (0..size - part.size).firstOrNull { at -> part.indices.all { this[at + it] == part[it] } } ?: -1

internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

private fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)

private fun ByteArray.i32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)

private fun ByteArray.u32(at: Int): Long = i32(at).toLong() and 0xFFFF_FFFFL

/**
 * Boards up to version 10 leave room for 24 cells, later ones for 32, which moves every later value. The board's own
 * version text is not a safe guide, so the layout is the one whose total voltage matches the sum of its cells.
 */
private fun statusOrNull(b: ByteArray): JkStatus? =
    listOf(24, 32).firstNotNullOfOrNull { room ->
        val shift = (room - 24) * 4
        val cells = (0 until room).map { b.u16(6 + it * 2) }.filter { it > 0 }
        val total = b.u32(118 + shift)
        val charge = b.u8(141 + shift)
        val full = b.u32(146 + shift)
        val fits = cells.isNotEmpty() && abs(cells.sum() - total) <= total * MATCH && charge <= 100 && full > 0
        if (!fits) return@firstNotNullOfOrNull null
        val faults = if (room == 32) b.i32(134 + shift) else b.u16(136 + shift)
        JkStatus(
            cellsMv = cells,
            voltageMv = total,
            currentMa = b.i32(126 + shift),
            chargePercent = charge,
            remainingMah = b.u32(142 + shift),
            fullMah = full,
            cycles = b.u32(150 + shift),
            temperaturesC = listOfNotNull(b.celsiusOrNull(130 + shift), b.celsiusOrNull(132 + shift)),
            fault = Faults.firstNotNullOfOrNull { (bit, warning) -> warning.takeIf { faults ushr bit and 1 == 1 } },
        )
    }

// Tenths of a degree. A sensor that is not fitted answers far outside any real temperature.
private fun ByteArray.celsiusOrNull(at: Int): Double? = (u16(at).toShort() / 10.0).takeIf { it in -50.0..150.0 }
