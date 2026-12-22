package id.velx.rdp

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import kotlin.math.hypot
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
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
import id.velx.rdp.service.RdpKeepAliveService
import id.velx.rdp.service.RdpSessionManager
import id.velx.rdp.ui.session.RdpSurfaceHost
import id.velx.rdp.ui.session.SessionScreen
import id.velx.rdp.ui.theme.VelxTheme

class RdpSessionActivity : ComponentActivity(), RdpSessionManager.UiObserver {

    private lateinit var repository: ProfileRepository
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
    private var endpointLabelState by mutableStateOf("")

    // Auto-Keyboard I-Beam detection state (waits for Windows cursor confirmation, never fires on stale state)
    private val uiHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var tapSequence: Long = 0L
    @Volatile
    private var lastTouchTapUptimeMs: Long = 0L
    @Volatile
    private var lastImeDismissedUptimeMs: Long = 0L
    @Volatile
    private var currentTextCursor: Boolean = false
    @Volatile
    private var cursorUpdateReceivedForTap: Boolean = false
    @Volatile
    private var lastBeamTapX: Int = -1
    @Volatile
    private var lastBeamTapY: Int = -1
    @Volatile
    private var currentTapX: Int = -1
    @Volatile
    private var currentTapY: Int = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        repository = ProfileRepository(this)
        appSettings = repository.loadSettings()
        resolutionPreset = appSettings.defaultResolution

        enableImmersiveFullscreen()
        maxRefreshRate = requestHighestRefreshRate()

        // Pressing Back while connected moves app to background instead of killing live RDP session
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (RdpSessionManager.isSessionAlive()) {
                    moveTaskToBack(true)
                } else {
                    finish()
                }
            }
        })

        val hasTarget = resolveIntentAndConnectIfNeeded(intent)
        if (!hasTarget) {
            finish()
            return
        }

        setContent {
            VelxTheme {
                SessionScreen(
                    endpointLabel = endpointLabelState,
                    sessionState = sessionState,
                    isFirstFrameReady = isFirstFrameReady,
                    inputMode = inputMode,
                    resolutionPreset = resolutionPreset,
                    autoKeyboardInTouch = appSettings.autoKeyboardInTouch,
                    activeModifiers = activeModifiers,
                    surfaceHostFactory = {
                        surfaceHost ?: RdpSurfaceHost(
                            context = this,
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
                            if (RdpSessionManager.desktopWidth > 0 && RdpSessionManager.desktopHeight > 0) {
                                hostView.updateDesktopSize(
                                    RdpSessionManager.desktopWidth,
                                    RdpSessionManager.desktopHeight
                                )
                            }
                        }
                    },
                    onToggleKeyboard = ::toggleKeyboard,
                    onImeDismissed = ::handleImeDismissed,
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveIntentAndConnectIfNeeded(intent)
    }

    override fun onStart() {
        super.onStart()
        RdpSessionManager.attachObserver(this)
        RdpKeepAliveService.notifyForeground(this)
        if (!RdpSessionManager.isSessionAlive() &&
            sessionState !is SessionState.Error &&
            host.isNotBlank()
        ) {
            // Only reconnect if the session was actually terminated (e.g. >2 hours in background)
            startConnection()
        }
    }

    override fun onStop() {
        super.onStop()
        releaseAllStickyModifiers()
        if (!isFinishing && RdpSessionManager.isSessionAlive()) {
            RdpKeepAliveService.notifyBackground(this)
        }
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
            RdpSessionManager.resizeDesktop(w, h)
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(AUTO_KB_TOKEN)
        releaseAllStickyModifiers()
        RdpSessionManager.detachObserver(this)
        super.onDestroy()
    }

    private fun resolveIntentAndConnectIfNeeded(targetIntent: Intent?): Boolean {
        val intentHost = targetIntent?.getStringExtra(EXTRA_HOST).orEmpty()

        // Resumed from Recents / Notification / Home "Kembali" banner while session is already live
        if (intentHost.isBlank()) {
            if (RdpSessionManager.isSessionAlive()) {
                host = RdpSessionManager.activeHost
                port = RdpSessionManager.activePort
                username = RdpSessionManager.activeUsername
                password = RdpSessionManager.activePassword
                performanceMode = RdpSessionManager.activePerfMode
                endpointLabelState = RdpSessionManager.endpointLabel()
                sessionState = RdpSessionManager.sessionState
                isFirstFrameReady = RdpSessionManager.firstFrameReady
                return true
            }
            return false
        }

        val intentPort = targetIntent?.getIntExtra(EXTRA_PORT, 3389) ?: 3389
        val intentUser = targetIntent?.getStringExtra(EXTRA_USERNAME).orEmpty()
        val intentPass = targetIntent?.getStringExtra(EXTRA_PASSWORD).orEmpty()
        val intentInputMode = InputMode.fromCode(targetIntent?.getIntExtra(EXTRA_INPUT_MODE, 0) ?: 0)
        val intentPerfMode = PerformanceMode.fromCode(targetIntent?.getIntExtra(EXTRA_PERF_MODE, 0) ?: 0)

        host = intentHost
        port = intentPort
        username = intentUser
        password = intentPass
        inputMode = intentInputMode
        performanceMode = intentPerfMode
        endpointLabelState = if (host.contains(':')) "[$host]:$port" else "$host:$port"
        surfaceHost?.setInputMode(inputMode)

        // If the exact same session is ALREADY connected, resume immediately without reconnecting!
        if (RdpSessionManager.isSameActiveSession(host, port, username)) {
            sessionState = RdpSessionManager.sessionState
            isFirstFrameReady = RdpSessionManager.firstFrameReady
            return true
        }

        startConnection()
        return true
    }

    private fun startConnection() {
        val (w, h) = resolveTargetResolution(resolutionPreset)
        isFirstFrameReady = false
        sessionState = SessionState.Connecting
        RdpSessionManager.startOrReconnect(
            context = this,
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
        RdpSessionManager.disconnectAndClear(this)
        finish()
    }

    private fun toggleKeyboard(currentlyVisible: Boolean) {
        if (currentlyVisible) {
            surfaceHost?.hideSoftKeyboard()
            enableImmersiveFullscreen()
        } else {
            surfaceHost?.showSoftKeyboard()
        }
    }

    private fun handleImeDismissed() {
        lastImeDismissedUptimeMs = SystemClock.uptimeMillis()
        uiHandler.removeCallbacksAndMessages(AUTO_KB_TOKEN)
        releaseAllStickyModifiers()
        enableImmersiveFullscreen()
    }

    private fun handleTouchTapForAutoKeyboard(remoteX: Int, remoteY: Int) {
        if (!appSettings.autoKeyboardInTouch || inputMode != InputMode.TOUCH) return

        val seq = ++tapSequence
        currentTapX = remoteX
        currentTapY = remoteY
        cursorUpdateReceivedForTap = false
        lastTouchTapUptimeMs = SystemClock.uptimeMillis()

        // Wait 240ms before considering an already-active I-Beam cursor:
        // - If user tapped a button/link/empty area, Windows replies with Arrow/Hand within ~50-180ms and cancels this.
        // - If user re-tapped the exact same input field while cursor stayed I-Beam, keyboard opens cleanly.
        uiHandler.removeCallbacksAndMessages(AUTO_KB_TOKEN)
        uiHandler.postAtTime({
            if (isFinishing || seq != tapSequence) return@postAtTime
            if (!appSettings.autoKeyboardInTouch || inputMode != InputMode.TOUCH) return@postAtTime
            val sinceDismiss = SystemClock.uptimeMillis() - lastImeDismissedUptimeMs
            if (!cursorUpdateReceivedForTap && currentTextCursor && sinceDismiss > 900L && lastBeamTapX >= 0) {
                val dist = hypot((currentTapX - lastBeamTapX).toDouble(), (currentTapY - lastBeamTapY).toDouble())
                if (dist <= 160.0) {
                    surfaceHost?.showSoftKeyboard()
                }
            }
        }, AUTO_KB_TOKEN, SystemClock.uptimeMillis() + 240L)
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
        RdpSessionManager.resizeDesktop(w, h)
        surfaceHost?.resetZoom()
    }

    private fun handleExtraKeyPress(key: ExtraKey) {
        if (key.isModifier) {
            if (key in activeModifiers) {
                RdpSessionManager.sendScancode(key.scancode, key.extended, false)
                activeModifiers = activeModifiers - key
            } else {
                RdpSessionManager.sendScancode(key.scancode, key.extended, true)
                activeModifiers = activeModifiers + key
            }
        } else {
            RdpSessionManager.sendScancodeTap(key.scancode, key.extended)
            releaseAllStickyModifiers()
        }
    }

    private fun handleCharWithStickyModifiers(ch: Char): Boolean {
        if (activeModifiers.isEmpty()) return false
        val spec = RdpKeyMap.scancodeForAsciiWithModifier(ch) ?: return false
        RdpSessionManager.sendScancodeTap(spec.scancode, spec.extended)
        releaseAllStickyModifiers()
        return true
    }

    private fun releaseAllStickyModifiers() {
        if (activeModifiers.isEmpty()) return
        val held = activeModifiers
        activeModifiers = emptySet()
        for (mod in held) {
            RdpSessionManager.sendScancode(mod.scancode, mod.extended, false)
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

    // --- RdpSessionManager.UiObserver callbacks (already on main thread) ---

    override fun onStateChanged(state: SessionState, firstFrameReady: Boolean) {
        sessionState = state
        isFirstFrameReady = firstFrameReady
    }

    override fun onDesktopSizeChanged(width: Int, height: Int) {
        surfaceHost?.updateDesktopSize(width, height)
    }

    override fun onTextCursorChanged(isTextCursor: Boolean) {
        currentTextCursor = isTextCursor
        cursorUpdateReceivedForTap = true

        if (!isTextCursor) {
            // Cursor switched to Arrow/Hand/etc. -> cancel any pending re-tap check
            uiHandler.removeCallbacksAndMessages(AUTO_KB_TOKEN)
            return
        }

        if (!appSettings.autoKeyboardInTouch || inputMode != InputMode.TOUCH) {
            return
        }

        val now = SystemClock.uptimeMillis()
        val sinceTap = now - lastTouchTapUptimeMs
        val sinceDismiss = now - lastImeDismissedUptimeMs
        if (sinceTap in 0L..850L && sinceDismiss > 900L) {
            lastBeamTapX = currentTapX
            lastBeamTapY = currentTapY
            lastTouchTapUptimeMs = 0L
            uiHandler.removeCallbacksAndMessages(AUTO_KB_TOKEN)
            surfaceHost?.showSoftKeyboard()
        }
    }

    override fun onSessionEnded() {
        RdpKeepAliveService.stop(this)
        if (!isFinishing) {
            finish()
        }
    }

    companion object {
        private val AUTO_KB_TOKEN = Any()
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_USERNAME = "extra_username"
        const val EXTRA_PASSWORD = "extra_password"
        const val EXTRA_INPUT_MODE = "extra_input_mode"
        const val EXTRA_PERF_MODE = "extra_perf_mode"
    }
}
