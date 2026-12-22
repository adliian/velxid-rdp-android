package id.velx.rdp.nativebridge

import android.view.Surface
import id.velx.rdp.model.PerformanceMode

class VelxRdpEngine(
    private val listener: Listener,
    homeDir: String,
    cacheDir: String
) {

    interface Listener {
        fun onConnecting()
        fun onConnected(desktopWidth: Int, desktopHeight: Int)
        fun onFirstFrameReady()
        fun onDisconnected(reason: String)
        fun onError(message: String)
        fun onDesktopResized(desktopWidth: Int, desktopHeight: Int)
        fun onTextCursorChanged(isTextCursor: Boolean)
    }

    @Volatile
    private var nativeHandle: Long = 0L

    init {
        nativeHandle = nativeCreateSession(listener, homeDir, cacheDir)
    }

    fun setSurface(surface: Surface?) {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeSetSurface(handle, surface)
        }
    }

    fun connect(
        host: String,
        port: Int,
        username: String,
        password: String,
        width: Int,
        height: Int,
        performanceMode: PerformanceMode
    ) {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeConnect(handle, host, port, username, password, width, height, performanceMode.code)
        }
    }

    fun disconnect() {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeDisconnect(handle)
        }
    }

    fun destroy() {
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) {
            nativeDestroySession(handle)
        }
    }

    fun sendMouseMove(x: Int, y: Int) {
        sendMouseEvent(PTR_FLAGS_MOVE, x, y)
    }

    fun sendLeftClick(x: Int, y: Int) {
        sendMouseEvent(PTR_FLAGS_MOVE, x, y)
        sendMouseEvent(PTR_FLAGS_DOWN or PTR_FLAGS_BUTTON1, x, y)
        sendMouseEvent(PTR_FLAGS_BUTTON1, x, y)
    }

    fun sendLeftDown(x: Int, y: Int) {
        sendMouseEvent(PTR_FLAGS_MOVE, x, y)
        sendMouseEvent(PTR_FLAGS_DOWN or PTR_FLAGS_BUTTON1, x, y)
    }

    fun sendLeftUp(x: Int, y: Int) {
        sendMouseEvent(PTR_FLAGS_BUTTON1, x, y)
    }

    fun sendRightClick(x: Int, y: Int) {
        // Move pointer to target coordinates before right-click so Windows/Chrome opens context menu reliably
        sendMouseEvent(PTR_FLAGS_MOVE, x, y)
        sendMouseEvent(PTR_FLAGS_DOWN or PTR_FLAGS_BUTTON2, x, y)
        sendMouseEvent(PTR_FLAGS_BUTTON2, x, y)
    }

    fun sendWheelVertical(deltaSteps: Int, x: Int, y: Int) {
        if (deltaSteps == 0) return
        val clamped = deltaSteps.coerceIn(-120, 120)
        val flags = if (clamped > 0) {
            PTR_FLAGS_WHEEL or (clamped and WHEEL_ROTATION_MASK)
        } else {
            // Two's complement 9-bit negative value + PTR_FLAGS_WHEEL_NEGATIVE
            val neg = (-clamped) and WHEEL_ROTATION_MASK
            PTR_FLAGS_WHEEL or PTR_FLAGS_WHEEL_NEGATIVE or ((0x200 - neg) and WHEEL_ROTATION_MASK)
        }
        sendMouseEvent(flags, x, y)
    }

    fun sendMouseEvent(flags: Int, x: Int, y: Int) {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeSendMouseEvent(handle, flags, x, y)
        }
    }

    fun sendScancode(scancode: Int, extended: Boolean, down: Boolean) {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeSendScancode(handle, scancode, extended, down)
        }
    }

    fun sendScancodeTap(scancode: Int, extended: Boolean) {
        sendScancode(scancode, extended, true)
        sendScancode(scancode, extended, false)
    }

    fun sendUnicodeChar(codePoint: Int) {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeSendUnicode(handle, codePoint, true)
            nativeSendUnicode(handle, codePoint, false)
        }
    }

    fun resizeDesktop(width: Int, height: Int): Boolean {
        val handle = nativeHandle
        return if (handle != 0L) {
            nativeResizeDesktop(handle, width, height)
        } else {
            false
        }
    }

    private external fun nativeCreateSession(listener: Listener, homeDir: String, cacheDir: String): Long
    private external fun nativeSetSurface(handle: Long, surface: Surface?)
    private external fun nativeConnect(
        handle: Long,
        host: String,
        port: Int,
        username: String,
        password: String,
        width: Int,
        height: Int,
        perfMode: Int
    )
    private external fun nativeDisconnect(handle: Long)
    private external fun nativeDestroySession(handle: Long)
    private external fun nativeSendMouseEvent(handle: Long, flags: Int, x: Int, y: Int)
    private external fun nativeSendScancode(handle: Long, scancode: Int, extended: Boolean, down: Boolean)
    private external fun nativeSendUnicode(handle: Long, codePoint: Int, down: Boolean)
    private external fun nativeResizeDesktop(handle: Long, width: Int, height: Int): Boolean

    companion object {
        // MS-RDPBCGR 2.2.8.1.1.3.1.1.3 Pointer Event Flags
        const val PTR_FLAGS_HWHEEL = 0x0400
        const val PTR_FLAGS_WHEEL = 0x0200
        const val PTR_FLAGS_WHEEL_NEGATIVE = 0x0100
        const val WHEEL_ROTATION_MASK = 0x01FF
        const val PTR_FLAGS_MOVE = 0x0800
        const val PTR_FLAGS_DOWN = 0x8000
        const val PTR_FLAGS_BUTTON1 = 0x1000 // Left
        const val PTR_FLAGS_BUTTON2 = 0x2000 // Right
        const val PTR_FLAGS_BUTTON3 = 0x4000 // Middle

        init {
            System.loadLibrary("velxrdp")
        }
    }
}
