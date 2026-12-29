package io.github.seijikohara.femto.data.devices

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

private const val RETRY_MS = 5_000L
private const val MAX_RETRY_MS = 60_000L
private const val TURN_MS = 20_000L
private const val CROWDED_AFTER = 3
private const val FRIDGE_MS = 10_000L
private const val ABOUT_MS = 2_000L
private const val QUIET_MS = 8_000L
private const val MAX_SILENT = 2
private const val IDENTIFY_MS = 12_000L
private const val MAX_FRIDGE_BYTES = 128

/**
 * Follows every one of [devices], by address. Each keeps its own connection. A head unit may not hold them all beside
 * its other Bluetooth devices, so when one cannot connect while another is connected, they are read in turn to check;
 * if the failing device still cannot connect with the radio free, normal concurrent connections resume.
 */
internal class DeviceMonitor(
    private val devices: Map<String, CampDeviceKind>,
    private val connect: (address: String, kind: CampDeviceKind) -> DeviceLink,
    private val received: (address: String, reply: DeviceReply) -> Unit,
    private val failed: (address: String, problem: DeviceProblem) -> Unit,
) {
    private val inTurn = MutableStateFlow(false)
    private val inTurnProbers = MutableStateFlow(emptySet<String>())
    private val connected = MutableStateFlow(emptySet<String>())

    @Volatile
    private var confirmedInTurn = false

    // Android connects to one Bluetooth device at a time, and reading in turn keeps the whole visit to one.
    private val radio = Mutex()

    suspend fun run() =
        coroutineScope {
            devices.forEach { (address, kind) -> launch { follow(address, kind) } }
        }

    private suspend fun follow(
        address: String,
        kind: CampDeviceKind,
    ) {
        var failures = 0
        while (true) {
            val probing = inTurn.value && address in inTurnProbers.value
            val answered = visit(address, kind)
            if (probing) {
                if (answered) confirmedInTurn = true
                inTurnProbers.update { it - address }
                if (!confirmedInTurn && inTurnProbers.value.isEmpty()) inTurn.value = false
            }
            failures = if (answered) 0 else failures + 1
            if (failures == CROWDED_AFTER && (connected.value - address).isNotEmpty() && !confirmedInTurn) {
                inTurnProbers.update { it + address }
                inTurn.value = true
            }
            delay(
                when {
                    !answered -> (RETRY_MS * failures).coerceAtMost(MAX_RETRY_MS)
                    inTurn.value -> TURN_MS
                    else -> RETRY_MS
                },
            )
        }
    }

    // One connection, to its end. True when the device gave a reading.
    private suspend fun visit(
        address: String,
        kind: CampDeviceKind,
    ): Boolean {
        var answered = false
        try {
            connect(address, kind).use { link ->
                if (inTurn.value) {
                    radio.withLock {
                        link.open()
                        link.converse(kind) {
                            answered = true
                            received(address, it)
                            false
                        }
                    }
                } else {
                    radio.withLock { link.open() }
                    link.converse(kind) { reply ->
                        answered = true
                        connected.update { it + address }
                        received(address, reply)
                        !inTurn.value
                    }
                }
            }
        } catch (e: IOException) {
            failed(address, (e as? DeviceException)?.problem ?: DeviceProblem.UNREACHABLE)
        } finally {
            connected.update { it - address }
        }
        return answered
    }
}

/**
 * Connect once and find out what the device is, or null when it is neither a battery nor a fridge this app reads.
 * Nothing is sent to a device without the services of one, and a device counts only once it has answered.
 */
internal suspend fun identify(connect: (pick: (List<GattServiceInfo>) -> SerialPort?) -> DeviceLink): CampDeviceKind? {
    var kind: CampDeviceKind? = null
    return try {
        connect { services ->
            // The fridge first: its service number belongs to nothing else, while many devices share the battery's.
            listOf(CampDeviceKind.FRIDGE, CampDeviceKind.BATTERY)
                .firstNotNullOfOrNull { each -> each.portOrNull(services)?.also { kind = each } }
        }.use { link ->
            link.open()
            kind?.takeIf {
                withTimeoutOrNull(IDENTIFY_MS) {
                    link.converse(it) { false }
                    true
                } == true
            }
        }
    } catch (e: DeviceException) {
        if (e.problem == DeviceProblem.UNSUPPORTED) null else throw e
    }
}

/** Ask the device for its state and hand over each reply, until [more] says to stop. */
private suspend fun DeviceLink.converse(
    kind: CampDeviceKind,
    more: (DeviceReply) -> Boolean,
) = when (kind) {
    CampDeviceKind.BATTERY -> {
        converseWithBattery(more)
    }

    CampDeviceKind.FRIDGE -> {
        converseWithFridge(more)
    }

    CampDeviceKind.SENSOR, CampDeviceKind.WATER, CampDeviceKind.GREY_TANK, CampDeviceKind.METERED_BATTERY -> {
        throw DeviceException(DeviceProblem.UNSUPPORTED)
    }
}

// The board repeats its status by itself once asked.
private suspend fun DeviceLink.converseWithBattery(more: (DeviceReply) -> Boolean) {
    val reader = JkReader()
    write(JkRequest.ABOUT.bytes())
    var asked = false
    var silent = 0
    while (true) {
        val statuses =
            withTimeoutOrNull(if (asked) QUIET_MS else ABOUT_MS) {
                var found = emptyList<JkStatus>()
                while (found.isEmpty()) found = reader.add(read())
                found
            }
        if (statuses?.all(more) == false) return
        if (statuses != null) silent = 0
        if (!asked || statuses == null) {
            if (asked && ++silent > MAX_SILENT) throw IOException("the battery stopped answering")
            asked = true
            write(JkRequest.STATUS.bytes())
        }
    }
}

// The fridge answers each request once.
private suspend fun DeviceLink.converseWithFridge(more: (DeviceReply) -> Boolean) {
    var silent = 0
    while (true) {
        write(fridgeQuery())
        val reading =
            withTimeoutOrNull(QUIET_MS) {
                var held = read()
                while (fridgeReadingOrNull(held) == null) {
                    held =
                        (held + read()).let { combined ->
                            if (combined.size > MAX_FRIDGE_BYTES) {
                                combined.copyOfRange(combined.size - MAX_FRIDGE_BYTES, combined.size)
                            } else {
                                combined
                            }
                        }
                }
                fridgeReadingOrNull(held)
            }
        if (reading == null) {
            if (++silent > MAX_SILENT) throw IOException("the fridge stopped answering")
            continue
        }
        silent = 0
        if (!more(reading)) return
        delay(FRIDGE_MS)
    }
}
