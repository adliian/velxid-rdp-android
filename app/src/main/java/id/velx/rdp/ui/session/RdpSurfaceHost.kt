package id.velx.rdp.ui.session

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import id.velx.rdp.input.RdpKeyMap
import id.velx.rdp.model.InputMode
import id.velx.rdp.service.RdpSessionManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Uncapped-FPS RDP rendering host with native SurfaceView + Direct Touch (natural scroll,
 * long-press right-click, double-tap-drag, pinch zoom) & Trackpad Mouse (precision curve,
 * long-press right-click, 2-finger scroll/right-click) + Android IME input sink.
 */
class RdpSurfaceHost(
    context: Context,
    private val maxDisplayRefreshRate: Float,
    private val onCommitWithStickyModifiers: (Char) -> Boolean,
    private val onTouchTap: (remoteX: Int, remoteY: Int) -> Unit
) : FrameLayout(context) {

    private val surfaceView = SurfaceView(context)
    private val cursorOverlay = CursorOverlayView(context)
    private val inputSink = RdpInputSinkView(context)

    private var desktopWidth: Int = 1280
    private var desktopHeight: Int = 720

    // Base fitted surface dimensions inside this container
    private var fittedWidth: Int = 1280
    private var fittedHeight: Int = 720

    // Viewport zoom & pan (GPU-accelerated SurfaceView transform)
    private var zoomScale: Float = 1f
    private var panX: Float = 0f
    private var panY: Float = 0f

    // Configurable behavior
    private var inputMode: InputMode = InputMode.TOUCH
    private var mouseSensitivity: Float = 1.0f
    private var naturalTouchScroll: Boolean = true

    // Remote cursor state
    private var cursorX: Float = 640f
    private var cursorY: Float = 360f

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressSlop = max(touchSlop * 1.6f, 26f)
    private val mainHandler = Handler(Looper.getMainLooper())

    // Touch mode state
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchLastY = 0f
    private var touchScrollAccum = 0f
    private var isTouchScrolling = false
    private var isDraggingTouch = false
    private var longPressFired = false
    private var isMultiTouchGesture = false
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var lastTouchTapUpTime = 0L
    private var lastTouchTapX = 0f
    private var lastTouchTapY = 0f

    // Trackpad mode state
    private var trackDownTime = 0L
    private var trackDownX = 0f
    private var trackDownY = 0f
    private var trackLastX = 0f
    private var trackLastY = 0f
    private var trackMoved = false
    private var trackLongPressFired = false
    private var twoFingerDownTime = 0L
    private var twoFingerMoved = false
    private var twoFingerLastY = 0f
    private var scrollAccumulator = 0f
    private var lastSingleTapUpTime = 0L
    private var trackpadLeftHold = false

    private val touchLongPressRunnable = Runnable {
        if (!isDraggingTouch && !isTouchScrolling && !isMultiTouchGesture && inputMode == InputMode.TOUCH) {
            longPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val (rx, ry) = screenToRemote(touchDownX, touchDownY)
            cursorX = rx.toFloat()
            cursorY = ry.toFloat()
            RdpSessionManager.sendRightClick(rx, ry)
        }
    }

    private val trackpadLongPressRunnable = Runnable {
        if (!trackMoved && !trackpadLeftHold && !isMultiTouchGesture && inputMode == InputMode.MOUSE) {
            trackLongPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            RdpSessionManager.sendRightClick(cursorX.roundToInt(), cursorY.roundToInt())
        }
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (inputMode != InputMode.TOUCH) return false
                val newScale = (zoomScale * detector.scaleFactor).coerceIn(1f, 4f)
                val factor = newScale / zoomScale
                zoomScale = newScale

                val focusOffsetX = detector.focusX - width / 2f
                val focusOffsetY = detector.focusY - height / 2f
                panX = (panX - focusOffsetX) * factor + focusOffsetX
                panY = (panY - focusOffsetY) * factor + focusOffsetY
                clampPanAndApply()
                return true
            }
        }
    )

    init {
        setBackgroundColor(0xFF09090B.toInt())
        clipChildren = true
        clipToPadding = true

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                configureHighRefreshRate(holder.surface)
                RdpSessionManager.setSurface(holder.surface)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                configureHighRefreshRate(holder.surface)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                RdpSessionManager.setSurface(null)
            }
        })

        addView(
            surfaceView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)
        )
        addView(
            cursorOverlay,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            inputSink,
            LayoutParams(1, 1)
        )
    }

    private fun configureHighRefreshRate(surface: Surface) {
        if (!surface.isValid || maxDisplayRefreshRate <= 0f) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    maxDisplayRefreshRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                surface.setFrameRate(
                    maxDisplayRefreshRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                )
            }
        } catch (_: Throwable) {
            // Safe fallback on OEM ROMs that restrict setFrameRate
        }
    }

    fun applyInteractionSettings(sensitivity: Float, naturalScroll: Boolean) {
        mouseSensitivity = sensitivity.coerceIn(0.4f, 2.0f)
        naturalTouchScroll = naturalScroll
    }

    fun setInputMode(mode: InputMode) {
        cancelLongPressCallbacks()
        if (trackpadLeftHold) {
            RdpSessionManager.sendLeftUp(cursorX.roundToInt(), cursorY.roundToInt())
            trackpadLeftHold = false
        }
        if (isDraggingTouch) {
            RdpSessionManager.sendLeftUp(cursorX.roundToInt(), cursorY.roundToInt())
            isDraggingTouch = false
        }
        inputMode = mode
        cursorOverlay.visibility = if (mode == InputMode.MOUSE) View.VISIBLE else View.GONE
        cursorOverlay.invalidate()
    }

    fun updateDesktopSize(newWidth: Int, newHeight: Int) {
        if (newWidth <= 0 || newHeight <= 0) return
        desktopWidth = newWidth
        desktopHeight = newHeight
        cursorX = cursorX.coerceIn(0f, (desktopWidth - 1).toFloat())
        cursorY = cursorY.coerceIn(0f, (desktopHeight - 1).toFloat())
        post {
            layoutFittedSurface()
            clampPanAndApply()
        }
    }

    fun resetZoom() {
        zoomScale = 1f
        panX = 0f
        panY = 0f
        clampPanAndApply()
    }

    fun showSoftKeyboard() {
        inputSink.requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(inputSink, InputMethodManager.SHOW_FORCED)
    }

    fun hideSoftKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(inputSink.windowToken, 0)
    }

    private fun cancelLongPressCallbacks() {
        mainHandler.removeCallbacks(touchLongPressRunnable)
        mainHandler.removeCallbacks(trackpadLongPressRunnable)
    }

    override fun onDetachedFromWindow() {
        cancelLongPressCallbacks()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutFittedSurface()
        clampPanAndApply()
    }

    private fun layoutFittedSurface() {
        if (width <= 0 || height <= 0 || desktopWidth <= 0 || desktopHeight <= 0) return
        val containerAspect = width.toFloat() / height.toFloat()
        val desktopAspect = desktopWidth.toFloat() / desktopHeight.toFloat()

        if (desktopAspect > containerAspect) {
            fittedWidth = width
            fittedHeight = (width / desktopAspect).roundToInt().coerceAtLeast(1)
        } else {
            fittedHeight = height
            fittedWidth = (height * desktopAspect).roundToInt().coerceAtLeast(1)
        }

        val lp = surfaceView.layoutParams as LayoutParams
        if (lp.width != fittedWidth || lp.height != fittedHeight) {
            lp.width = fittedWidth
            lp.height = fittedHeight
            lp.gravity = Gravity.CENTER
            surfaceView.layoutParams = lp
        }
    }

    private fun clampPanAndApply() {
        if (zoomScale <= 1.001f) {
            zoomScale = 1f
            panX = 0f
            panY = 0f
        } else {
            val scaledW = fittedWidth * zoomScale
            val scaledH = fittedHeight * zoomScale
            val maxPanX = max(0f, (scaledW - width) / 2f)
            val maxPanY = max(0f, (scaledH - height) / 2f)
            panX = panX.coerceIn(-maxPanX, maxPanX)
            panY = panY.coerceIn(-maxPanY, maxPanY)
        }

        surfaceView.scaleX = zoomScale
        surfaceView.scaleY = zoomScale
        surfaceView.translationX = panX
        surfaceView.translationY = panY
        cursorOverlay.invalidate()
    }

    private fun screenToRemote(sx: Float, sy: Float): Pair<Int, Int> {
        val centerX = width / 2f + panX
        val centerY = height / 2f + panY
        val scaledW = (fittedWidth * zoomScale).coerceAtLeast(1f)
        val scaledH = (fittedHeight * zoomScale).coerceAtLeast(1f)
        val left = centerX - scaledW / 2f
        val top = centerY - scaledH / 2f

        val normX = ((sx - left) / scaledW).coerceIn(0f, 1f)
        val normY = ((sy - top) / scaledH).coerceIn(0f, 1f)
        val rx = (normX * (desktopWidth - 1)).roundToInt().coerceIn(0, desktopWidth - 1)
        val ry = (normY * (desktopHeight - 1)).roundToInt().coerceIn(0, desktopHeight - 1)
        return rx to ry
    }

    private fun remoteToScreen(rx: Float, ry: Float): Pair<Float, Float> {
        val centerX = width / 2f + panX
        val centerY = height / 2f + panY
        val scaledW = fittedWidth * zoomScale
        val scaledH = fittedHeight * zoomScale
        val left = centerX - scaledW / 2f
        val top = centerY - scaledH / 2f

        val sx = left + (rx / max(1, desktopWidth - 1)) * scaledW
        val sy = top + (ry / max(1, desktopHeight - 1)) * scaledH
        return sx to sy
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return when (inputMode) {
            InputMode.TOUCH -> handleDirectTouch(event)
            InputMode.MOUSE -> handleTrackpadMouse(event)
        }
    }

    private fun handleDirectTouch(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                touchLastY = event.y
                touchScrollAccum = 0f
                isTouchScrolling = false
                isDraggingTouch = false
                longPressFired = false
                isMultiTouchGesture = false
                mainHandler.removeCallbacks(touchLongPressRunnable)

                // Double-tap-and-hold initiates deliberate left-button drag (e.g. moving windows or selecting text)
                val isDoubleTapHold = (event.eventTime - lastTouchTapUpTime < 280L) &&
                    hypot(event.x - lastTouchTapX, event.y - lastTouchTapY) < longPressSlop * 2.5f

                if (isDoubleTapHold) {
                    isDraggingTouch = true
                    val (rx, ry) = screenToRemote(event.x, event.y)
                    cursorX = rx.toFloat()
                    cursorY = ry.toFloat()
                    RdpSessionManager.sendLeftDown(rx, ry)
                } else {
                    mainHandler.postDelayed(touchLongPressRunnable, 400L)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                mainHandler.removeCallbacks(touchLongPressRunnable)
                if (isDraggingTouch) {
                    val (rx, ry) = screenToRemote(event.x, event.y)
                    RdpSessionManager.sendLeftUp(rx, ry)
                    isDraggingTouch = false
                }
                isTouchScrolling = false
                isMultiTouchGesture = true
                if (event.pointerCount >= 2) {
                    lastMidX = (event.getX(0) + event.getX(1)) / 2f
                    lastMidY = (event.getY(0) + event.getY(1)) / 2f
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (isMultiTouchGesture && event.pointerCount >= 2) {
                    val midX = (event.getX(0) + event.getX(1)) / 2f
                    val midY = (event.getY(0) + event.getY(1)) / 2f
                    if (!scaleDetector.isInProgress) {
                        panX += (midX - lastMidX)
                        panY += (midY - lastMidY)
                        clampPanAndApply()
                    }
                    lastMidX = midX
                    lastMidY = midY
                } else if (!isMultiTouchGesture && !longPressFired) {
                    val dist = hypot(event.x - touchDownX, event.y - touchDownY)
                    if (dist > longPressSlop) {
                        mainHandler.removeCallbacks(touchLongPressRunnable)
                    }

                    if (isDraggingTouch) {
                        val (rx, ry) = screenToRemote(event.x, event.y)
                        cursorX = rx.toFloat()
                        cursorY = ry.toFloat()
                        RdpSessionManager.sendMouseMove(rx, ry)
                    } else if (naturalTouchScroll) {
                        // Natural touch scroll: 1-finger drag scrolls Chrome/apps smoothly without selecting text!
                        if (!isTouchScrolling && dist > touchSlop) {
                            isTouchScrolling = true
                            val (rx, ry) = screenToRemote(touchDownX, touchDownY)
                            cursorX = rx.toFloat()
                            cursorY = ry.toFloat()
                            RdpSessionManager.sendMouseMove(rx, ry)
                        }
                        if (isTouchScrolling) {
                            val dy = event.y - touchLastY
                            touchLastY = event.y
                            touchScrollAccum += dy
                            val stepPx = 22f
                            if (abs(touchScrollAccum) >= stepPx) {
                                val steps = (touchScrollAccum / stepPx).toInt()
                                touchScrollAccum -= steps * stepPx
                                RdpSessionManager.sendWheelVertical(
                                    steps * 60,
                                    cursorX.roundToInt(),
                                    cursorY.roundToInt()
                                )
                            }
                        }
                    } else {
                        // Classic direct drag mode (if user turned off Natural Touch Scroll in Settings)
                        if (dist > touchSlop) {
                            isDraggingTouch = true
                            val (startRx, startRy) = screenToRemote(touchDownX, touchDownY)
                            cursorX = startRx.toFloat()
                            cursorY = startRy.toFloat()
                            RdpSessionManager.sendLeftDown(startRx, startRy)
                        }
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(touchLongPressRunnable)
                if (!isMultiTouchGesture && !longPressFired) {
                    val (rx, ry) = screenToRemote(event.x, event.y)
                    cursorX = rx.toFloat()
                    cursorY = ry.toFloat()
                    if (isDraggingTouch) {
                        RdpSessionManager.sendLeftUp(rx, ry)
                    } else if (!isTouchScrolling && event.actionMasked == MotionEvent.ACTION_UP) {
                        RdpSessionManager.sendLeftClick(rx, ry)
                        lastTouchTapUpTime = event.eventTime
                        lastTouchTapX = event.x
                        lastTouchTapY = event.y
                        onTouchTap(rx, ry)
                    }
                }
                isTouchScrolling = false
                isDraggingTouch = false
                longPressFired = false
                isMultiTouchGesture = false
            }
        }
        return true
    }

    private fun handleTrackpadMouse(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                trackDownTime = event.eventTime
                trackDownX = event.x
                trackDownY = event.y
                trackLastX = event.x
                trackLastY = event.y
                trackMoved = false
                trackLongPressFired = false
                twoFingerMoved = false
                isMultiTouchGesture = false
                mainHandler.removeCallbacks(trackpadLongPressRunnable)

                // Double-tap-and-hold initiates left-button drag in trackpad mode
                if (event.eventTime - lastSingleTapUpTime < 250L) {
                    trackpadLeftHold = true
                    RdpSessionManager.sendLeftDown(cursorX.roundToInt(), cursorY.roundToInt())
                } else {
                    // Long-press in Mouse mode reliably triggers Right Click
                    mainHandler.postDelayed(trackpadLongPressRunnable, 400L)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                mainHandler.removeCallbacks(trackpadLongPressRunnable)
                if (trackpadLeftHold) {
                    RdpSessionManager.sendLeftUp(cursorX.roundToInt(), cursorY.roundToInt())
                    trackpadLeftHold = false
                }
                isMultiTouchGesture = true
                twoFingerDownTime = event.eventTime
                twoFingerMoved = false
                scrollAccumulator = 0f
                if (event.pointerCount >= 2) {
                    twoFingerLastY = (event.getY(0) + event.getY(1)) / 2f
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (isMultiTouchGesture && event.pointerCount >= 2) {
                    val midY = (event.getY(0) + event.getY(1)) / 2f
                    val dy = midY - twoFingerLastY
                    twoFingerLastY = midY
                    if (abs(dy) > 2f) {
                        twoFingerMoved = true
                        scrollAccumulator += dy
                        val stepPx = 24f
                        if (abs(scrollAccumulator) >= stepPx) {
                            val ticks = (scrollAccumulator / stepPx).toInt()
                            scrollAccumulator -= ticks * stepPx
                            RdpSessionManager.sendWheelVertical(
                                ticks * 60,
                                cursorX.roundToInt(),
                                cursorY.roundToInt()
                            )
                        }
                    }
                } else if (!isMultiTouchGesture && !trackLongPressFired && event.pointerCount == 1) {
                    val totalDist = hypot(event.x - trackDownX, event.y - trackDownY)
                    if (totalDist > longPressSlop) {
                        mainHandler.removeCallbacks(trackpadLongPressRunnable)
                    }

                    val dx = event.x - trackLastX
                    val dy = event.y - trackLastY
                    trackLastX = event.x
                    trackLastY = event.y

                    val speed = hypot(dx, dy)
                    if (totalDist > 6f || speed > 3f) {
                        trackMoved = true
                    }

                    if (trackMoved || trackpadLeftHold) {
                        // Controlled precision sensitivity curve (calmer default, adjustable in Settings)
                        val baseScale = desktopWidth.toFloat() / max(1, fittedWidth).toFloat()
                        val accel = (0.72f + (speed / 48f).coerceAtMost(0.55f)) * baseScale * mouseSensitivity
                        cursorX = (cursorX + dx * accel).coerceIn(0f, (desktopWidth - 1).toFloat())
                        cursorY = (cursorY + dy * accel).coerceIn(0f, (desktopHeight - 1).toFloat())

                        RdpSessionManager.sendMouseMove(cursorX.roundToInt(), cursorY.roundToInt())
                        cursorOverlay.invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (isMultiTouchGesture && !twoFingerMoved && event.pointerCount == 2) {
                    val elapsed = event.eventTime - twoFingerDownTime
                    if (elapsed < 300L) {
                        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        RdpSessionManager.sendRightClick(cursorX.roundToInt(), cursorY.roundToInt())
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(trackpadLongPressRunnable)
                if (trackpadLeftHold) {
                    RdpSessionManager.sendLeftUp(cursorX.roundToInt(), cursorY.roundToInt())
                    trackpadLeftHold = false
                } else if (!isMultiTouchGesture && !trackLongPressFired && !trackMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                    val elapsed = event.eventTime - trackDownTime
                    if (elapsed < 320L) {
                        RdpSessionManager.sendLeftClick(cursorX.roundToInt(), cursorY.roundToInt())
                        lastSingleTapUpTime = event.eventTime
                    }
                }
                isMultiTouchGesture = false
                trackMoved = false
                trackLongPressFired = false
                twoFingerMoved = false
            }
        }
        return true
    }

    private inner class CursorOverlayView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        private val pointerPath = Path()

        init {
            visibility = GONE
        }

        override fun onDraw(canvas: Canvas) {
            if (inputMode != InputMode.MOUSE) return
            val (sx, sy) = remoteToScreen(cursorX, cursorY)
            val s = resources.displayMetrics.density

            pointerPath.reset()
            pointerPath.moveTo(sx, sy)
            pointerPath.lineTo(sx, sy + 18f * s)
            pointerPath.lineTo(sx + 5f * s, sy + 13.5f * s)
            pointerPath.lineTo(sx + 9.5f * s, sy + 21f * s)
            pointerPath.lineTo(sx + 12f * s, sy + 19.5f * s)
            pointerPath.lineTo(sx + 7.5f * s, sy + 12.5f * s)
            pointerPath.lineTo(sx + 13.5f * s, sy + 12.5f * s)
            pointerPath.close()

            canvas.drawPath(pointerPath, fillPaint)
            canvas.drawPath(pointerPath, strokePaint)
        }
    }

    private inner class RdpInputSinkView(context: Context) : View(context) {
        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        override fun onCheckIsTextEditor(): Boolean = true

        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or
                EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                EditorInfo.IME_ACTION_NONE
            return object : BaseInputConnection(this, false) {
                override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                    if (text.isNullOrEmpty()) return true
                    val str = text.toString()
                    var i = 0
                    while (i < str.length) {
                        val cp = str.codePointAt(i)
                        val charCount = Character.charCount(cp)
                        if (charCount == 1 && onCommitWithStickyModifiers(str[i])) {
                            // Handled as modifier+scancode combo (e.g. CTRL+C)
                        } else if (cp == '\n'.code || cp == '\r'.code) {
                            RdpSessionManager.sendScancodeTap(0x1C, false)
                        } else if (cp == '\t'.code) {
                            RdpSessionManager.sendScancodeTap(0x0F, false)
                        } else {
                            RdpSessionManager.sendUnicodeChar(cp)
                        }
                        i += charCount
                    }
                    return true
                }

                override fun performEditorAction(editorAction: Int): Boolean {
                    // Ensure Enter/Search/Go/Done button on Gboard, Samsung, Xiaomi keyboards always sends RDP Enter
                    RdpSessionManager.sendScancodeTap(0x1C, false)
                    return true
                }

                override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                    repeat(max(1, beforeLength)) {
                        RdpSessionManager.sendScancodeTap(0x0E, false) // Backspace
                    }
                    return true
                }

                override fun sendKeyEvent(event: KeyEvent): Boolean {
                    return dispatchKeyToRdp(event)
                }
            }
        }

        override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
            return if (dispatchKeyToRdp(event)) true else super.onKeyDown(keyCode, event)
        }

        override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
            return if (dispatchKeyToRdp(event)) true else super.onKeyUp(keyCode, event)
        }

        private fun dispatchKeyToRdp(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK ||
                event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
            ) {
                return false
            }

            val down = event.action == KeyEvent.ACTION_DOWN
            val up = event.action == KeyEvent.ACTION_UP
            if (!down && !up) return false

            // Control keys (Enter, Tab, Backspace, Delete, Esc) MUST ALWAYS send real RDP scancodes,
            // never Unicode control chars (e.g. Enter has unicodeChar=10 which Windows Chrome ignores).
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    RdpSessionManager.sendScancode(0x1C, false, down)
                    return true
                }
                KeyEvent.KEYCODE_DEL -> {
                    RdpSessionManager.sendScancode(0x0E, false, down)
                    return true
                }
                KeyEvent.KEYCODE_TAB -> {
                    RdpSessionManager.sendScancode(0x0F, false, down)
                    return true
                }
                KeyEvent.KEYCODE_ESCAPE -> {
                    RdpSessionManager.sendScancode(0x01, false, down)
                    return true
                }
                KeyEvent.KEYCODE_FORWARD_DEL -> {
                    RdpSessionManager.sendScancode(0x53, true, down)
                    return true
                }
            }

            val unicode = event.unicodeChar
            if (unicode >= 0x20 && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
                if (down) {
                    val ch = unicode.toChar()
                    if (!onCommitWithStickyModifiers(ch)) {
                        RdpSessionManager.sendUnicodeChar(unicode)
                    }
                }
                return true
            }

            val spec = RdpKeyMap.fromAndroidKeyCode(event.keyCode) ?: return false
            RdpSessionManager.sendScancode(spec.scancode, spec.extended, down)
            return true
        }
    }
}
