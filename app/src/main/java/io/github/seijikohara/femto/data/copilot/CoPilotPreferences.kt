package io.github.seijikohara.femto.data.copilot

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class CoPilotSettings(
    val ignoreSystemFontScale: Boolean = false,
    val speedSensitiveVolume: Boolean = false,
    val fatigueReminder: Boolean = true,
    val speedLimitBadge: Boolean = false,
    val lockEditWhileMoving: Boolean = true,
    val wayBackBubble: Boolean = false,
    val showTonightCard: Boolean = false,
    val showTripPlanCard: Boolean = true,
    val keepPhoneRemoteOn: Boolean = false,
)

internal data class ParkedLocation(
    val latitude: Double,
    val longitude: Double,
    val savedAtMs: Long,
    val label: String? = null,
)

/**
 * Lightweight SharedPreferences-backed store for Road-Trip Co-Pilot toggles and the
 * auto-recorded "Where I Parked" pin. Shared in-process so Settings, Home, Camp Remote,
 * and the floating Way-Back bubble stay reactively in sync without touching DisplaySettings.
 */
internal object CoPilotStore {
    private const val PREFS_NAME = "goodmiles_copilot"
    private const val KEY_IGNORE_FONT_SCALE = "ignore_system_font_scale"
    private const val KEY_SPEED_VOLUME = "speed_sensitive_volume"
    private const val KEY_FATIGUE_REMINDER = "fatigue_reminder"
    private const val KEY_SPEED_LIMIT = "speed_limit_badge"
    private const val KEY_LOCK_EDIT = "lock_edit_while_moving"
    private const val KEY_WAY_BACK_BUBBLE = "way_back_bubble"
    private const val KEY_SHOW_TONIGHT_CARD = "show_tonight_card"
    private const val KEY_SHOW_TRIP_PLAN_CARD = "show_trip_plan_card"
    private const val KEY_KEEP_PHONE_REMOTE = "keep_phone_remote_on"
    private const val KEY_PARKED_LAT = "parked_lat"
    private const val KEY_PARKED_LON = "parked_lon"
    private const val KEY_PARKED_AT = "parked_at_ms"
    private const val KEY_PARKED_LABEL = "parked_label"
    private const val KEY_REMOTE_TOKEN = "remote_token"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _settings = MutableStateFlow(CoPilotSettings())
    val settings: StateFlow<CoPilotSettings> = _settings.asStateFlow()

    private val _parked = MutableStateFlow<ParkedLocation?>(null)
    val parked: StateFlow<ParkedLocation?> = _parked.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _settings.value =
            CoPilotSettings(
                ignoreSystemFontScale = sp.getBoolean(KEY_IGNORE_FONT_SCALE, false),
                speedSensitiveVolume = sp.getBoolean(KEY_SPEED_VOLUME, false),
                fatigueReminder = sp.getBoolean(KEY_FATIGUE_REMINDER, true),
                speedLimitBadge = sp.getBoolean(KEY_SPEED_LIMIT, false),
                lockEditWhileMoving = sp.getBoolean(KEY_LOCK_EDIT, true),
                wayBackBubble = sp.getBoolean(KEY_WAY_BACK_BUBBLE, false),
                showTonightCard = sp.getBoolean(KEY_SHOW_TONIGHT_CARD, false),
                showTripPlanCard = sp.getBoolean(KEY_SHOW_TRIP_PLAN_CARD, true),
                keepPhoneRemoteOn = sp.getBoolean(KEY_KEEP_PHONE_REMOTE, false),
            )
        val savedAt = sp.getLong(KEY_PARKED_AT, 0L)
        if (savedAt > 0L) {
            val lat = java.lang.Double.longBitsToDouble(sp.getLong(KEY_PARKED_LAT, 0L))
            val lon = java.lang.Double.longBitsToDouble(sp.getLong(KEY_PARKED_LON, 0L))
            if (lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)) {
                _parked.value = ParkedLocation(lat, lon, savedAt, sp.getString(KEY_PARKED_LABEL, null))
            }
        }
    }

    fun update(transform: (CoPilotSettings) -> CoPilotSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs?.edit()?.apply {
            putBoolean(KEY_IGNORE_FONT_SCALE, next.ignoreSystemFontScale)
            putBoolean(KEY_SPEED_VOLUME, next.speedSensitiveVolume)
            putBoolean(KEY_FATIGUE_REMINDER, next.fatigueReminder)
            putBoolean(KEY_SPEED_LIMIT, next.speedLimitBadge)
            putBoolean(KEY_LOCK_EDIT, next.lockEditWhileMoving)
            putBoolean(KEY_WAY_BACK_BUBBLE, next.wayBackBubble)
            putBoolean(KEY_SHOW_TONIGHT_CARD, next.showTonightCard)
            putBoolean(KEY_SHOW_TRIP_PLAN_CARD, next.showTripPlanCard)
            putBoolean(KEY_KEEP_PHONE_REMOTE, next.keepPhoneRemoteOn)
            apply()
        }
    }

    fun saveParked(location: ParkedLocation) {
        _parked.value = location
        prefs?.edit()?.apply {
            putLong(KEY_PARKED_LAT, java.lang.Double.doubleToRawLongBits(location.latitude))
            putLong(KEY_PARKED_LON, java.lang.Double.doubleToRawLongBits(location.longitude))
            putLong(KEY_PARKED_AT, location.savedAtMs)
            putString(KEY_PARKED_LABEL, location.label)
            apply()
        }
    }

    fun clearParked() {
        _parked.value = null
        prefs?.edit()?.apply {
            remove(KEY_PARKED_LAT)
            remove(KEY_PARKED_LON)
            remove(KEY_PARKED_AT)
            remove(KEY_PARKED_LABEL)
            apply()
        }
    }

    /** Returns the persistent 80-bit Phone Remote pairing token, creating one on first use. */
    fun remoteToken(): String {
        val existing = prefs?.getString(KEY_REMOTE_TOKEN, null)
        if (!existing.isNullOrBlank() && existing.length >= 16) return existing
        return resetRemoteToken()
    }

    /** Rotates the Phone Remote pairing token so previously scanned QR links are revoked. */
    fun resetRemoteToken(): String {
        val fresh =
            ByteArray(10)
                .also { java.security.SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }
        prefs?.edit()?.apply {
            putString(KEY_REMOTE_TOKEN, fresh)
            apply()
        }
        return fresh
    }
}
