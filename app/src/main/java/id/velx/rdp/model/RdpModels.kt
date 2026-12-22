package id.velx.rdp.model

import java.util.UUID

enum class InputMode(val code: Int, val label: String) {
    TOUCH(0, "Sentuh"),
    MOUSE(1, "Mouse");

    companion object {
        fun fromCode(code: Int): InputMode = entries.firstOrNull { it.code == code } ?: TOUCH
    }
}

enum class PerformanceMode(val code: Int, val label: String) {
    STANDARD(0, "Standar"),
    GAME_FAST(1, "Game / Cepat");

    companion object {
        fun fromCode(code: Int): PerformanceMode = entries.firstOrNull { it.code == code } ?: STANDARD
    }
}

enum class ResolutionPreset(val code: Int, val label: String, val width: Int, val height: Int) {
    NATIVE(0, "Native", 0, 0),
    HD_720P(1, "720p", 1280, 720),
    FHD_1080P(2, "1080p", 1920, 1080);

    companion object {
        fun fromCode(code: Int): ResolutionPreset = entries.firstOrNull { it.code == code } ?: NATIVE
    }
}

data class AppSettings(
    val mouseSensitivity: Float = 1.0f,
    val autoKeyboardInTouch: Boolean = false,
    val naturalTouchScroll: Boolean = true,
    val defaultResolution: ResolutionPreset = ResolutionPreset.NATIVE,
    val showWatermark: Boolean = true
)

data class ParsedEndpoint(
    val host: String,
    val port: Int,
    val isIpv6: Boolean = false
) {
    fun displayAddress(): String {
        return if (isIpv6) "[$host]:$port" else "$host:$port"
    }
}

sealed class HostParseResult {
    data class Valid(val endpoint: ParsedEndpoint) : HostParseResult()
    data class Invalid(val error: String) : HostParseResult()
}

data class ConnectionProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val rawHostInput: String,
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val inputMode: InputMode = InputMode.TOUCH,
    val performanceMode: PerformanceMode = PerformanceMode.STANDARD,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun displayTitle(): String {
        return name.trim().ifEmpty {
            if (host.contains(':')) "[$host]:$port" else "$host:$port"
        }
    }

    fun displaySubtitle(): String {
        val endpoint = if (host.contains(':')) "[$host]:$port" else "$host:$port"
        return if (username.isNotBlank()) "$username • $endpoint" else endpoint
    }
}

sealed class SessionState {
    data object Idle : SessionState()
    data object Connecting : SessionState()
    data class Connected(val desktopWidth: Int, val desktopHeight: Int) : SessionState()
    data class Error(val message: String) : SessionState()
    data class Disconnected(val reason: String) : SessionState()
}
