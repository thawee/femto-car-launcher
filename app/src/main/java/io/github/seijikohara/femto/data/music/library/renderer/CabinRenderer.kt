package io.github.seijikohara.femto.data.music.library.renderer

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import androidx.core.content.edit
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.music.library.isLocalAddress
import io.github.seijikohara.femto.data.music.library.libraryUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

internal const val DEFAULT_CABIN_NAME = "Campervan"

internal fun cabinNickname(input: String?): String =
    input
        .orEmpty()
        .filterNot { it.isISOControl() }
        .trim()
        .take(40)
        .ifBlank { DEFAULT_CABIN_NAME }

internal data class RendererOptions(
    val nickname: String = DEFAULT_CABIN_NAME,
    val enabled: Boolean = false,
    val allowVolume: Boolean = false,
    val autoSwitch: Boolean = true,
)

internal class RendererSettings(
    context: Context,
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("cabin_renderer", Context.MODE_PRIVATE)

    fun read() =
        RendererOptions(
            cabinNickname(prefs.getString("nickname", null)),
            prefs.getBoolean("enabled", false),
            prefs.getBoolean("volume", false),
            prefs.getBoolean("switch", true),
        )

    fun save(options: RendererOptions) {
        prefs.edit {
            putString("nickname", cabinNickname(options.nickname))
            putBoolean("enabled", options.enabled)
            putBoolean("volume", options.allowVolume)
            putBoolean("switch", options.autoSwitch)
        }
        CabinRenderer.shared
            .get(app)
            .options.value = read()
    }

    fun uuid(): String =
        prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("id", it) } }
}

internal class CabinRenderer private constructor(
    private val app: Context,
) {
    private val settings = RendererSettings(app)
    val options = MutableStateFlow(settings.read())

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            options.collectLatest { config ->
                val token = config.nickname.replace(Regex("[^a-zA-Z0-9._-]+"), "-").trim('-')
                libraryUserAgent = "${token.ifEmpty { DEFAULT_CABIN_NAME }}/1.0 (Goodmiles Cabin)"
                if (config.enabled) listen(config)
            }
        }
    }

    // Rebind when a head unit joins another hotspot, including networks without internet access.
    private suspend fun listen(config: RendererOptions) {
        val uuid = settings.uuid()
        while (currentCoroutineContext().isActive) {
            try {
                val link = wifiLink()
                if (link != null) {
                    val lock = app.getSystemService(WifiManager::class.java)?.createMulticastLock("Cabin:DLNA")
                    lock?.acquire()
                    try {
                        val playback = RendererPlayback(app, config, link)
                        val server = RendererServer(link, config.nickname, uuid, playback::state, playback::execute)
                        try {
                            coroutineScope {
                                val job = launch { server.run() }
                                do {
                                    delay(4000)
                                } while (job.isActive && wifiLink() == link)
                                job.cancelAndJoin()
                            }
                        } finally {
                            playback.close()
                        }
                    } finally {
                        if (lock?.isHeld == true) lock.release()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("CabinRenderer", "Wi-Fi renderer unavailable", failure)
            }
            delay(3000)
        }
    }

    private fun wifiLink(): WifiLink? =
        NetworkInterface.getNetworkInterfaces()?.toList()?.firstNotNullOfOrNull { device ->
            if (!device.name.startsWith("wlan") && !device.name.startsWith("ap") &&
                !device.name.startsWith("swlan")
            ) {
                return@firstNotNullOfOrNull null
            }
            device.interfaceAddresses.firstNotNullOfOrNull { entry ->
                val ip = entry.address as? Inet4Address
                if (ip != null && ip.isSiteLocalAddress && isLocalAddress(ip.hostAddress.orEmpty())) {
                    WifiLink(ip, entry.networkPrefixLength.toInt())
                } else {
                    null
                }
            }
        }

    companion object {
        val shared = ProcessSingleton(::CabinRenderer)
    }
}
