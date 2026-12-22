package id.velx.rdp.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.model.SessionState
import id.velx.rdp.nativebridge.VelxRdpEngine

/**
 * Process-scoped holder for the active RDP engine so switching apps or Android
 * recreating RdpSessionActivity never forces a reconnect while the session is alive.
 */
object RdpSessionManager : VelxRdpEngine.Listener {

    interface UiObserver {
        fun onStateChanged(state: SessionState, firstFrameReady: Boolean)
        fun onDesktopSizeChanged(width: Int, height: Int)
        fun onTextCursorChanged(isTextCursor: Boolean)
        fun onSessionEnded()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var engine: VelxRdpEngine? = null

    @Volatile
    private var uiObserver: UiObserver? = null

    @Volatile
    var sessionState: SessionState = SessionState.Idle
        private set

    @Volatile
    var firstFrameReady: Boolean = false
        private set

    @Volatile
    var desktopWidth: Int = 1280
        private set

    @Volatile
    var desktopHeight: Int = 720
        private set

    @Volatile
    var activeHost: String = ""
        private set

    @Volatile
    var activePort: Int = 3389
        private set

    @Volatile
    var activeUsername: String = ""
        private set

    @Volatile
    var activePassword: String = ""
        private set

    @Volatile
    var activePerfMode: PerformanceMode = PerformanceMode.STANDARD
        private set

    fun isSameActiveSession(host: String, port: Int, username: String): Boolean {
        val alive = sessionState is SessionState.Connected || sessionState is SessionState.Connecting
        return alive && engine != null &&
            activeHost == host &&
            activePort == port &&
            activeUsername == username
    }

    fun isSessionAlive(): Boolean {
        return engine != null && (sessionState is SessionState.Connected || sessionState is SessionState.Connecting)
    }

    fun endpointLabel(): String {
        return if (activeHost.contains(':')) "[$activeHost]:$activePort" else "$activeHost:$activePort"
    }

    fun attachObserver(observer: UiObserver) {
        uiObserver = observer
        observer.onStateChanged(sessionState, firstFrameReady)
        if (desktopWidth > 0 && desktopHeight > 0) {
            observer.onDesktopSizeChanged(desktopWidth, desktopHeight)
        }
    }

    fun detachObserver(observer: UiObserver) {
        if (uiObserver === observer) {
            uiObserver = null
        }
    }

    @Synchronized
    fun startOrReconnect(
        context: Context,
        host: String,
        port: Int,
        username: String,
        password: String,
        width: Int,
        height: Int,
        performanceMode: PerformanceMode
    ) {
        // Tear down any previous session cleanly before starting a new target
        engine?.let {
            it.disconnect()
            it.destroy()
        }
        engine = null

        activeHost = host
        activePort = port
        activeUsername = username
        activePassword = password
        activePerfMode = performanceMode
        desktopWidth = width
        desktopHeight = height
        firstFrameReady = false
        sessionState = SessionState.Connecting

        val appCtx = context.applicationContext
        val newEngine = VelxRdpEngine(
            listener = this,
            homeDir = appCtx.filesDir.absolutePath,
            cacheDir = appCtx.cacheDir.absolutePath
        )
        engine = newEngine

        RdpKeepAliveService.start(appCtx, endpointLabel())
        notifyObserverState()

        newEngine.connect(
            host = host,
            port = port,
            username = username,
            password = password,
            width = width,
            height = height,
            performanceMode = performanceMode
        )
    }

    @Synchronized
    fun disconnectAndClear(context: Context) {
        engine?.let {
            it.disconnect()
            it.destroy()
        }
        engine = null
        firstFrameReady = false
        sessionState = SessionState.Idle
        RdpKeepAliveService.stop(context.applicationContext)
    }

    fun setSurface(surface: Surface?) {
        engine?.setSurface(surface)
    }

    fun sendMouseMove(x: Int, y: Int) {
        engine?.sendMouseMove(x, y)
    }

    fun sendLeftClick(x: Int, y: Int) {
        engine?.sendLeftClick(x, y)
    }

    fun sendLeftDown(x: Int, y: Int) {
        engine?.sendLeftDown(x, y)
    }

    fun sendLeftUp(x: Int, y: Int) {
        engine?.sendLeftUp(x, y)
    }

    fun sendRightClick(x: Int, y: Int) {
        engine?.sendRightClick(x, y)
    }

    fun sendWheelVertical(deltaSteps: Int, x: Int, y: Int) {
        engine?.sendWheelVertical(deltaSteps, x, y)
    }

    fun sendScancode(scancode: Int, extended: Boolean, down: Boolean) {
        engine?.sendScancode(scancode, extended, down)
    }

    fun sendScancodeTap(scancode: Int, extended: Boolean) {
        engine?.sendScancodeTap(scancode, extended)
    }

    fun sendUnicodeChar(codePoint: Int) {
        engine?.sendUnicodeChar(codePoint)
    }

    fun resizeDesktop(width: Int, height: Int): Boolean {
        return engine?.resizeDesktop(width, height) ?: false
    }

    private fun notifyObserverState() {
        val state = sessionState
        val ready = firstFrameReady
        mainHandler.post {
            uiObserver?.onStateChanged(state, ready)
        }
    }

    // --- VelxRdpEngine.Listener (called from native thread) ---

    override fun onConnecting() {
        firstFrameReady = false
        sessionState = SessionState.Connecting
        notifyObserverState()
    }

    override fun onConnected(desktopWidth: Int, desktopHeight: Int) {
        this.desktopWidth = desktopWidth
        this.desktopHeight = desktopHeight
        sessionState = SessionState.Connected(desktopWidth, desktopHeight)
        mainHandler.post {
            uiObserver?.onStateChanged(sessionState, firstFrameReady)
            uiObserver?.onDesktopSizeChanged(desktopWidth, desktopHeight)
        }
        // Fallback safety so initial loading overlay never stays stuck on idle black screen
        mainHandler.postDelayed({
            if (sessionState is SessionState.Connected && !firstFrameReady) {
                firstFrameReady = true
                uiObserver?.onStateChanged(sessionState, true)
            }
        }, 1500L)
    }

    override fun onFirstFrameReady() {
        firstFrameReady = true
        notifyObserverState()
    }

    override fun onDesktopResized(desktopWidth: Int, desktopHeight: Int) {
        this.desktopWidth = desktopWidth
        this.desktopHeight = desktopHeight
        sessionState = SessionState.Connected(desktopWidth, desktopHeight)
        mainHandler.post {
            uiObserver?.onStateChanged(sessionState, firstFrameReady)
            uiObserver?.onDesktopSizeChanged(desktopWidth, desktopHeight)
        }
    }

    override fun onTextCursorChanged(isTextCursor: Boolean) {
        mainHandler.post {
            uiObserver?.onTextCursorChanged(isTextCursor)
        }
    }

    override fun onDisconnected(reason: String) {
        firstFrameReady = false
        sessionState = SessionState.Disconnected(reason)
        mainHandler.post {
            uiObserver?.onStateChanged(sessionState, false)
            uiObserver?.onSessionEnded()
        }
    }

    override fun onError(message: String) {
        firstFrameReady = false
        sessionState = SessionState.Error(message)
        notifyObserverState()
    }
}
