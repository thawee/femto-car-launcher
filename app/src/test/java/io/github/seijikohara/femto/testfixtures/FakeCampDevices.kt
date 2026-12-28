package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDeviceSource
import io.github.seijikohara.femto.data.devices.CampDeviceStore
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [CampDeviceStore]. */
internal class FakeCampDeviceStore : CampDeviceStore {
    override val devices = MutableStateFlow(emptyList<CampDevice>())

    override suspend fun saveDevice(device: CampDevice) =
        devices.update { all -> all.filterNot { it.address == device.address } + device }

    override suspend fun deleteDevice(address: String) =
        devices.update { all -> all.filterNot { it.address == address } }
}

/** A [CampDeviceSource] without Bluetooth: [kinds] says what each address turns out to be. */
internal class FakeCampDevices(
    private val store: CampDeviceStore = FakeCampDeviceStore(),
) : CampDeviceSource,
    CampDeviceStore by store {
    override val views = MutableStateFlow(emptyList<CampDeviceView>())
    override val paused = MutableStateFlow(false)
    val around = MutableStateFlow(emptyList<NearbyDevice>())
    val kinds = mutableMapOf<String, CampDeviceKind>()
    var problem: DeviceProblem? = null

    override fun setPaused(paused: Boolean) {
        this.paused.value = paused
    }

    override fun searchProblemOrNull(): DeviceProblem? = problem

    override fun nearby(): Flow<List<NearbyDevice>> = around

    override suspend fun identify(address: String): CampDeviceKind? = kinds[address]
}
