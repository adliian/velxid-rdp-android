package id.velx.rdp

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import id.velx.rdp.data.ProfileRepository
import id.velx.rdp.input.ExtraKey
import id.velx.rdp.input.RdpKeyMap
import id.velx.rdp.model.AppSettings
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.model.ResolutionPreset
import id.velx.rdp.model.SessionState
import id.velx.rdp.nativebridge.VelxRdpEngine
import id.velx.rdp.ui.session.RdpSurfaceHost
import id.velx.rdp.ui.session.SessionScreen
import id.velx.rdp.ui.theme.VelxTheme

class RdpSessionActivity : ComponentActivity(), VelxRdpEngine.Listener {

    private lateinit var repository: ProfileRepository
    private lateinit var engine: VelxRdpEngine
    private var surfaceHost: RdpSurfaceHost? = null

    private var host: String = ""
    private var port: Int = 3389
    private var username: String = ""
    private var password: String = ""
    private var performanceMode: PerformanceMode = PerformanceMode.STANDARD
    private var maxRefreshRate: Float = 60f

    private var appSettings by mutableStateOf(AppSettings())
    private var sessionState by mutableStateOf<SessionState>(SessionState.Connecting)
    private var isFirstFrameReady by mutableStateOf(false)
    private var inputMode by mutableStateOf(InputMode.TOUCH)
    private var resolutionPreset by mutableStateOf(ResolutionPreset.NATIVE)
    private var activeModifiers by mutableStateOf<Set<ExtraKey>>(emptySet())
    private var keyboardBarRequested by mutableStateOf(false)

    // Auto-Keyboard I-Beam detection state (only active when user enables Auto-Keyboard in Touch mode)
    @Volatile
    private var isTextCursorActive: Boolean = false
    @Volatile
    private var lastTouchTapUptimeMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        repository = ProfileRepository(this)
        appSettings = repository.loadSettings()

        host = intent.getStringExtra(EXTRA_HOST).orEmpty()
        port = intent.getIntExtra(EXTRA_PORT, 3389)
        username = intent.getStringExtra(EXTRA_USERNAME).orEmpty()
        password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
        inputMode = InputMode.fromCode(intent.getIntExtra(EXTRA_INPUT_MODE, 0))
        performanceMode = PerformanceMode.fromCode(intent.getIntExtra(EXTRA_PERF_MODE, 0))
        resolutionPreset = appSettings.defaultResolution

        if (host.isBlank()) {
            finish()
            return
        }

        enableImmersiveFullscreen()
        maxRefreshRate = requestHighestRefreshRate()

        engine = VelxRdpEngine(
            listener = this,
            homeDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath
        )

        val endpointLabel = if (host.contains(':')) "[$host]:$port" else "$host:$port"

        setContent {
            VelxTheme {
                SessionScreen(
                    endpointLabel = endpointLabel,
                    sessionState = sessionState,
                    isFirstFrameReady = isFirstFrameReady,
                    inputMode = inputMode,
                    resolutionPreset = resolutionPreset,
                    autoKeyboardInTouch = appSettings.autoKeyboardInTouch,
                    showWatermark = appSettings.showWatermark,
                    activeModifiers = activeModifiers,
                    keyboardBarRequested = keyboardBarRequested,
                    surfaceHostFactory = {
                        surfaceHost ?: RdpSurfaceHost(
                            context = this,
                            engine = engine,
                            maxDisplayRefreshRate = maxRefreshRate,
                            onCommitWithStickyModifiers = ::handleCharWithStickyModifiers,
                            onTouchTap = ::handleTouchTapForAutoKeyboard
                        ).also { hostView ->
                            surfaceHost = hostView
                            hostView.applyInteractionSettings(
                                sensitivity = appSettings.mouseSensitivity,
                                naturalScroll = appSettings.naturalTouchScroll
                            )
                            hostView.setInputMode(inputMode)
                        }
                    },
                    onToggleKeyboard = ::toggleKeyboard,
                    onToggleInputMode = ::toggleInputMode,
                    onToggleAutoKeyboard = ::updateAutoKeyboard,
                    onResetView = { surfaceHost?.resetZoom() },
                    onSelectResolution = ::applyResolutionPreset,
                    onExtraKeyPress = ::handleExtraKeyPress,
                    onReconnect = ::startConnection,
                    onDisconnect = ::disconnectAndFinish
                )
            }
        }

        startConnection()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableImmersiveFullscreen()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableImmersiveFullscreen()
        if (resolutionPreset == ResolutionPreset.NATIVE && sessionState is SessionState.Connected) {
            val (w, h) = computeNativeResolution()
            engine.resizeDesktop(w, h)
        }
    }

    override fun onDestroy() {
        releaseAllStickyModifiers()
        if (::engine.isInitialized) {
            engine.disconnect()
            engine.destroy()
        }
        super.onDestroy()
    }

    private fun startConnection() {
        val (w, h) = resolveTargetResolution(resolutionPreset)
        isFirstFrameReady = false
        sessionState = SessionState.Connecting
        engine.connect(
            host = host,
            port = port,
            username = username,
            password = password,
            width = w,
            height = h,
            performanceMode = performanceMode
        )
    }

    private fun disconnectAndFinish() {
        releaseAllStickyModifiers()
        engine.disconnect()
        finish()
    }

    private fun toggleKeyboard() {
        keyboardBarRequested = !keyboardBarRequested
        if (keyboardBarRequested) {
            surfaceHost?.showSoftKeyboard()
        } else {
            surfaceHost?.hideSoftKeyboard()
            enableImmersiveFullscreen()
        }
    }

    private fun openKeyboardForAutoInput() {
        if (!keyboardBarRequested) {
            keyboardBarRequested = true
            surfaceHost?.showSoftKeyboard()
        }
    }

    private fun handleTouchTapForAutoKeyboard() {
        if (!appSettings.autoKeyboardInTouch || inputMode != InputMode.TOUCH) return
        lastTouchTapUptimeMs = SystemClock.uptimeMillis()
        if (isTextCursorActive) {
            openKeyboardForAutoInput()
        }
    }

    private fun updateAutoKeyboard(enabled: Boolean) {
        val updated = appSettings.copy(autoKeyboardInTouch = enabled)
        appSettings = updated
        repository.saveSettings(updated)
    }

    private fun toggleInputMode() {
        inputMode = if (inputMode == InputMode.TOUCH) InputMode.MOUSE else InputMode.TOUCH
        surfaceHost?.setInputMode(inputMode)
    }

    private fun applyResolutionPreset(preset: ResolutionPreset) {
        resolutionPreset = preset
        val (w, h) = resolveTargetResolution(preset)
        engine.resizeDesktop(w, h)
        surfaceHost?.resetZoom()
    }

    private fun handleExtraKeyPress(key: ExtraKey) {
        if (key.isModifier) {
            if (key in activeModifiers) {
                engine.sendScancode(key.scancode, key.extended, false)
                activeModifiers = activeModifiers - key
            } else {
                engine.sendScancode(key.scancode, key.extended, true)
                activeModifiers = activeModifiers + key
            }
        } else {
            engine.sendScancodeTap(key.scancode, key.extended)
            releaseAllStickyModifiers()
        }
    }

    private fun handleCharWithStickyModifiers(ch: Char): Boolean {
        if (activeModifiers.isEmpty()) return false
        val spec = RdpKeyMap.scancodeForAsciiWithModifier(ch) ?: return false
        engine.sendScancodeTap(spec.scancode, spec.extended)
        releaseAllStickyModifiers()
        return true
    }

    private fun releaseAllStickyModifiers() {
        if (activeModifiers.isEmpty()) return
        val held = activeModifiers
        activeModifiers = emptySet()
        for (mod in held) {
            engine.sendScancode(mod.scancode, mod.extended, false)
        }
    }

    private fun resolveTargetResolution(preset: ResolutionPreset): Pair<Int, Int> {
        return when (preset) {
            ResolutionPreset.NATIVE -> computeNativeResolution()
            ResolutionPreset.HD_720P -> 1280 to 720
            ResolutionPreset.FHD_1080P -> 1920 to 1080
        }
    }

    private fun computeNativeResolution(): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        val rawW = maxOf(metrics.widthPixels, metrics.heightPixels)
        val rawH = minOf(metrics.widthPixels, metrics.heightPixels)

        val scale = if (rawW > 1920) 1920f / rawW.toFloat() else 1f
        val targetW = ((rawW * scale).toInt() and 3.inv()).coerceAtLeast(640)
        val targetH = ((rawH * scale).toInt() and 3.inv()).coerceAtLeast(480)
        return targetW to targetH
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    @Suppress("DEPRECATION")
    private fun requestHighestRefreshRate(): Float {
        val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            this.display
        } else {
            windowManager.defaultDisplay
        }
        val activeMode = display?.mode ?: return 60f
        val supported = display.supportedModes ?: return activeMode.refreshRate

        val bestMode = supported
            .filter { it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: supported.maxByOrNull { it.refreshRate }
            ?: activeMode

        val params = window.attributes
        params.preferredDisplayModeId = bestMode.modeId
        window.attributes = params
        return bestMode.refreshRate
    }

    // --- VelxRdpEngine.Listener callbacks (invoked from native thread) ---

    override fun onConnecting() {
        runOnUiThread {
            isFirstFrameReady = false
            sessionState = SessionState.Connecting
        }
    }

    override fun onConnected(desktopWidth: Int, desktopHeight: Int) {
        runOnUiThread {
            sessionState = SessionState.Connected(desktopWidth, desktopHeight)
            surfaceHost?.updateDesktopSize(desktopWidth, desktopHeight)
            // Safety fallback so initial overlay never stays stuck on an idle black screen
            window.decorView.postDelayed({
                if (!isFinishing && sessionState is SessionState.Connected) {
                    isFirstFrameReady = true
                }
            }, 1500L)
        }
    }

    override fun onFirstFrameReady() {
        runOnUiThread {
            isFirstFrameReady = true
        }
    }

    override fun onDesktopResized(desktopWidth: Int, desktopHeight: Int) {
        runOnUiThread {
            sessionState = SessionState.Connected(desktopWidth, desktopHeight)
            surfaceHost?.updateDesktopSize(desktopWidth, desktopHeight)
        }
    }

    override fun onTextCursorChanged(isTextCursor: Boolean) {
        isTextCursorActive = isTextCursor
        if (isTextCursor && appSettings.autoKeyboardInTouch && inputMode == InputMode.TOUCH) {
            val sinceTap = SystemClock.uptimeMillis() - lastTouchTapUptimeMs
            if (sinceTap in 0..1000L) {
                runOnUiThread {
                    openKeyboardForAutoInput()
                }
            }
        }
    }

    override fun onDisconnected(reason: String) {
        runOnUiThread {
            sessionState = SessionState.Disconnected(reason)
            if (!isFinishing) {
                finish()
            }
        }
    }

    override fun onError(message: String) {
        runOnUiThread {
            sessionState = SessionState.Error(message)
        }
    }

    companion object {
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_USERNAME = "extra_username"
        const val EXTRA_PASSWORD = "extra_password"
        const val EXTRA_INPUT_MODE = "extra_input_mode"
        const val EXTRA_PERF_MODE = "extra_perf_mode"
    }
}
