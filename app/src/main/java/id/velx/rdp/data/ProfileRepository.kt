package id.velx.rdp.data

import android.content.Context
import id.velx.rdp.model.AppSettings
import id.velx.rdp.model.ConnectionProfile
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.model.ResolutionPreset
import org.json.JSONArray
import org.json.JSONObject

class ProfileRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadProfiles(): List<ConnectionProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ConnectionProfile(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            rawHostInput = obj.optString("rawHostInput", obj.optString("host")),
                            host = obj.optString("host"),
                            port = obj.optInt("port", 3389),
                            username = obj.optString("username"),
                            password = obj.optString("password"),
                            inputMode = InputMode.fromCode(obj.optInt("inputMode", 0)),
                            performanceMode = PerformanceMode.fromCode(obj.optInt("performanceMode", 0)),
                            updatedAt = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun saveProfile(profile: ConnectionProfile): List<ConnectionProfile> {
        val current = loadProfiles().toMutableList()
        val existingIndex = current.indexOfFirst {
            it.id == profile.id || (it.host.equals(profile.host, ignoreCase = true) && it.port == profile.port && it.username == profile.username)
        }
        val updated = profile.copy(updatedAt = System.currentTimeMillis())
        if (existingIndex >= 0) {
            current[existingIndex] = updated.copy(id = current[existingIndex].id)
        } else {
            current.add(0, updated)
        }
        persist(current)
        return current.sortedByDescending { it.updatedAt }
    }

    fun deleteProfile(profileId: String): List<ConnectionProfile> {
        val updated = loadProfiles().filterNot { it.id == profileId }
        persist(updated)
        return updated
    }

    fun saveLastUsed(rawHost: String, username: String, inputMode: InputMode, performanceMode: PerformanceMode) {
        prefs.edit()
            .putString(KEY_LAST_HOST, rawHost)
            .putString(KEY_LAST_USER, username)
            .putInt(KEY_LAST_INPUT_MODE, inputMode.code)
            .putInt(KEY_LAST_PERF_MODE, performanceMode.code)
            .apply()
    }

    fun loadLastUsedHost(): String = prefs.getString(KEY_LAST_HOST, "") ?: ""
    fun loadLastUsedUser(): String = prefs.getString(KEY_LAST_USER, "") ?: ""
    fun loadLastInputMode(): InputMode = InputMode.fromCode(prefs.getInt(KEY_LAST_INPUT_MODE, 0))
    fun loadLastPerfMode(): PerformanceMode = PerformanceMode.fromCode(prefs.getInt(KEY_LAST_PERF_MODE, 0))

    fun loadSettings(): AppSettings = AppSettings(
        mouseSensitivity = prefs.getFloat(KEY_MOUSE_SENSITIVITY, 1.0f).coerceIn(0.4f, 2.0f),
        autoKeyboardInTouch = prefs.getBoolean(KEY_AUTO_KEYBOARD_TOUCH, true),
        naturalTouchScroll = prefs.getBoolean(KEY_NATURAL_TOUCH_SCROLL, true),
        defaultResolution = ResolutionPreset.fromCode(prefs.getInt(KEY_DEFAULT_RESOLUTION, 0)),
        showWatermark = prefs.getBoolean(KEY_SHOW_WATERMARK, true)
    )

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putFloat(KEY_MOUSE_SENSITIVITY, settings.mouseSensitivity.coerceIn(0.4f, 2.0f))
            .putBoolean(KEY_AUTO_KEYBOARD_TOUCH, settings.autoKeyboardInTouch)
            .putBoolean(KEY_NATURAL_TOUCH_SCROLL, settings.naturalTouchScroll)
            .putInt(KEY_DEFAULT_RESOLUTION, settings.defaultResolution.code)
            .putBoolean(KEY_SHOW_WATERMARK, settings.showWatermark)
            .apply()
    }

    private fun persist(profiles: List<ConnectionProfile>) {
        val array = JSONArray()
        for (p in profiles) {
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("rawHostInput", p.rawHostInput)
                put("host", p.host)
                put("port", p.port)
                put("username", p.username)
                put("password", p.password)
                put("inputMode", p.inputMode.code)
                put("performanceMode", p.performanceMode.code)
                put("updatedAt", p.updatedAt)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "velxid_rdp_local_store"
        private const val KEY_PROFILES = "profiles_v1"
        private const val KEY_LAST_HOST = "last_host"
        private const val KEY_LAST_USER = "last_user"
        private const val KEY_LAST_INPUT_MODE = "last_input_mode"
        private const val KEY_LAST_PERF_MODE = "last_perf_mode"
        private const val KEY_MOUSE_SENSITIVITY = "set_mouse_sensitivity"
        private const val KEY_AUTO_KEYBOARD_TOUCH = "set_auto_keyboard_touch_v2"
        private const val KEY_NATURAL_TOUCH_SCROLL = "set_natural_touch_scroll"
        private const val KEY_DEFAULT_RESOLUTION = "set_default_resolution"
        private const val KEY_SHOW_WATERMARK = "set_show_watermark"
    }
}
