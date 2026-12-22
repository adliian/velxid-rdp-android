package id.velx.rdp.ui.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.velx.rdp.input.ExtraKey
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.ResolutionPreset
import id.velx.rdp.model.SessionState
import id.velx.rdp.ui.theme.VelxColors
import kotlin.math.roundToInt

@Composable
fun SessionScreen(
    endpointLabel: String,
    sessionState: SessionState,
    inputMode: InputMode,
    resolutionPreset: ResolutionPreset,
    autoKeyboardInTouch: Boolean,
    showWatermark: Boolean,
    activeModifiers: Set<ExtraKey>,
    keyboardBarRequested: Boolean,
    surfaceHostFactory: () -> RdpSurfaceHost,
    onToggleKeyboard: () -> Unit,
    onToggleInputMode: () -> Unit,
    onToggleAutoKeyboard: (Boolean) -> Unit,
    onResetView: () -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onExtraKeyPress: (ExtraKey) -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val showExtraKeysBar = isImeVisible || keyboardBarRequested

    var moreMenuExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VelxColors.Background)
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val barApproxWidthPx = with(density) { 290.dp.toPx() }

        // Dock initially centered at top edge, draggable anywhere on screen
        var offsetX by remember {
            mutableFloatStateOf(((maxWidthPx - barApproxWidthPx) / 2f).coerceAtLeast(8f))
        }
        var offsetY by remember { mutableFloatStateOf(with(density) { 10.dp.toPx() }) }

        // 1. Native Uncapped-FPS SurfaceView Host
        AndroidView(
            factory = { surfaceHostFactory() },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Subtle Non-Interactive VELXID Watermark (bottom-right)
        if (showWatermark && sessionState is SessionState.Connected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = if (showExtraKeysBar) 64.dp else 10.dp)
            ) {
                Text(
                    text = "VELXID RDP",
                    color = Color(0x55FAFAFA),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp
                )
            }
        }

        // 3. Draggable Top Quick Control Bar (1-tap Keyboard + 1-tap Sentuh/Mouse + Menu)
        val clampedX = offsetX.coerceIn(8f, (maxWidthPx - barApproxWidthPx).coerceAtLeast(8f))
        val clampedY = offsetY.coerceIn(8f, (maxHeightPx - with(density) { 60.dp.toPx() }).coerceAtLeast(8f))

        Column(
            modifier = Modifier
                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VelxColors.OverlayBg)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
                    .pointerInput(maxWidthPx, maxHeightPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(
                                8f,
                                (maxWidthPx - barApproxWidthPx).coerceAtLeast(8f)
                            )
                            offsetY = (offsetY + dragAmount.y).coerceIn(
                                8f,
                                (maxHeightPx - 60.dp.toPx()).coerceAtLeast(8f)
                            )
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Status dot + VELXID mini tag (drag handle area)
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when (sessionState) {
                                    is SessionState.Connected -> VelxColors.StatusConnected
                                    is SessionState.Error -> VelxColors.StatusError
                                    else -> VelxColors.TextSecondary
                                }
                            )
                    )
                    Text(
                        text = "VELXID",
                        color = VelxColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp
                    )
                }

                // Direct 1-tap Keyboard Button
                TopQuickButton(
                    icon = Icons.Outlined.Keyboard,
                    label = "Key",
                    active = showExtraKeysBar,
                    onClick = {
                        moreMenuExpanded = false
                        onToggleKeyboard()
                    }
                )

                // Direct 1-tap Sentuh / Mouse Mode Switch
                TopQuickButton(
                    icon = if (inputMode == InputMode.TOUCH) Icons.Outlined.TouchApp else Icons.Outlined.Mouse,
                    label = inputMode.label,
                    active = inputMode == InputMode.MOUSE,
                    onClick = onToggleInputMode
                )

                // More options button (Reset / Resolusi / Auto-Key / Putus)
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (moreMenuExpanded) VelxColors.SurfaceElevated else VelxColors.Surface)
                        .border(1.dp, VelxColors.Border, RoundedCornerShape(8.dp))
                        .clickable { moreMenuExpanded = !moreMenuExpanded },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (moreMenuExpanded) Icons.Outlined.Close else Icons.Outlined.MoreVert,
                        contentDescription = "Menu",
                        tint = VelxColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Secondary Compact Menu Dropdown (Reset, Resolusi, Auto-Keyboard, Putus)
            if (moreMenuExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .widthIn(min = 276.dp, max = 310.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(VelxColors.OverlayBg)
                        .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Resolution Presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Resolusi",
                            color = VelxColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ResolutionPreset.entries.forEach { preset ->
                                val selected = preset == resolutionPreset
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) VelxColors.ButtonPrimaryBg else VelxColors.Background)
                                        .border(1.dp, VelxColors.Border, RoundedCornerShape(6.dp))
                                        .clickable {
                                            onSelectResolution(preset)
                                            moreMenuExpanded = false
                                        }
                                        .padding(horizontal = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = preset.label,
                                        color = if (selected) VelxColors.ButtonPrimaryFg else VelxColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Auto-Keyboard toggle (for Touch mode, OFF by default)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Auto-Keyboard (Sentuh)",
                            color = VelxColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Switch(
                            checked = autoKeyboardInTouch,
                            onCheckedChange = onToggleAutoKeyboard,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VelxColors.ButtonPrimaryFg,
                                checkedTrackColor = VelxColors.ButtonPrimaryBg,
                                uncheckedThumbColor = VelxColors.TextSecondary,
                                uncheckedTrackColor = VelxColors.Background,
                                uncheckedBorderColor = VelxColors.Border
                            )
                        )
                    }

                    // Reset Zoom + Putus (Red)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(VelxColors.Surface)
                                .border(1.dp, VelxColors.Border, RoundedCornerShape(8.dp))
                                .clickable {
                                    onResetView()
                                    moreMenuExpanded = false
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FitScreen,
                                contentDescription = "Reset",
                                tint = VelxColors.TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Reset Zoom",
                                color = VelxColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(VelxColors.StatusError)
                                .clickable(onClick = onDisconnect),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PowerSettingsNew,
                                contentDescription = "Putus",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Putus",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 4. Extra Keys Bar directly above Android Keyboard
        if (showExtraKeysBar) {
            ExtraKeysToolbar(
                activeModifiers = activeModifiers,
                onKeyPress = onExtraKeyPress,
                onHideKeyboard = onToggleKeyboard,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
            )
        }

        // 5. Connecting / Error State Overlay
        when (sessionState) {
            is SessionState.Connecting -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xD909090B)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 260.dp, max = 340.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VelxColors.Surface)
                            .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "VELXID RDP",
                            color = VelxColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.5.sp
                        )
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = VelxColors.TextPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = "Menghubungkan",
                            color = VelxColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = endpointLabel,
                            color = VelxColors.TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VelxColors.Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = VelxColors.TextPrimary)
                        ) {
                            Text("Batal", color = VelxColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            is SessionState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xE609090B)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 280.dp, max = 360.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VelxColors.Surface)
                            .border(1.dp, VelxColors.StatusError, RoundedCornerShape(12.dp))
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Koneksi Gagal",
                            color = VelxColors.StatusError,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = sessionState.message,
                            color = VelxColors.TextPrimary,
                            fontSize = 13.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, VelxColors.Border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = VelxColors.TextPrimary)
                            ) {
                                Text("Kembali", color = VelxColors.TextPrimary)
                            }
                            Button(
                                onClick = onReconnect,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VelxColors.ButtonPrimaryBg,
                                    contentColor = VelxColors.ButtonPrimaryFg
                                )
                            ) {
                                Text("Coba Lagi", color = VelxColors.ButtonPrimaryFg, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            else -> Unit
        }
    }
}

@Composable
private fun TopQuickButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) VelxColors.ButtonPrimaryBg else VelxColors.Surface)
            .border(
                1.dp,
                if (active) VelxColors.ButtonPrimaryBg else VelxColors.Border,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) VelxColors.ButtonPrimaryFg else VelxColors.TextPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (active) VelxColors.ButtonPrimaryFg else VelxColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun ExtraKeysToolbar(
    activeModifiers: Set<ExtraKey>,
    onKeyPress: (ExtraKey) -> Unit,
    onHideKeyboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = VelxColors.Surface,
        border = BorderStroke(1.dp, VelxColors.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExtraKey.entries.forEach { key ->
                val isActive = key in activeModifiers
                Box(
                    modifier = Modifier
                        .height(42.dp)
                        .widthIn(min = 46.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) VelxColors.ButtonPrimaryBg else VelxColors.Background)
                        .border(
                            1.dp,
                            if (isActive) VelxColors.ButtonPrimaryBg else VelxColors.Border,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable { onKeyPress(key) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = key.label,
                        color = if (isActive) VelxColors.ButtonPrimaryFg else VelxColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(VelxColors.Background)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(6.dp))
                    .clickable(onClick = onHideKeyboard)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Tutup Keyboard",
                    tint = VelxColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
