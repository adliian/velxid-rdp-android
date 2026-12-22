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
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
    activeModifiers: Set<ExtraKey>,
    keyboardBarRequested: Boolean,
    surfaceHostFactory: () -> RdpSurfaceHost,
    onToggleKeyboard: () -> Unit,
    onToggleInputMode: () -> Unit,
    onResetView: () -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onExtraKeyPress: (ExtraKey) -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val showExtraKeysBar = isImeVisible || keyboardBarRequested

    var fabExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VelxColors.Background)
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }

        // Initial pill position near top-right corner
        var offsetX by remember { mutableFloatStateOf((maxWidthPx - with(density) { 88.dp.toPx() }).coerceAtLeast(16f)) }
        var offsetY by remember { mutableFloatStateOf(with(density) { 18.dp.toPx() }) }

        // 1. Native Uncapped-FPS SurfaceView Host
        AndroidView(
            factory = { surfaceHostFactory() },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Draggable Floating Action Bar
        val clampedX = offsetX.coerceIn(8f, (maxWidthPx - with(density) { 72.dp.toPx() }).coerceAtLeast(8f))
        val clampedY = offsetY.coerceIn(8f, (maxHeightPx - with(density) { 64.dp.toPx() }).coerceAtLeast(8f))

        if (!fabExpanded) {
            // Compact Draggable Pill
            Row(
                modifier = Modifier
                    .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(VelxColors.OverlayBg)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(24.dp))
                    .pointerInput(maxWidthPx, maxHeightPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(
                                8f,
                                (maxWidthPx - 72.dp.toPx()).coerceAtLeast(8f)
                            )
                            offsetY = (offsetY + dragAmount.y).coerceIn(
                                8f,
                                (maxHeightPx - 64.dp.toPx()).coerceAtLeast(8f)
                            )
                        }
                    }
                    .clickable { fabExpanded = true }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (sessionState) {
                                is SessionState.Connected -> VelxColors.StatusConnected
                                is SessionState.Error -> VelxColors.StatusError
                                else -> VelxColors.TextSecondary
                            }
                        )
                )
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = "Menu RDP",
                    tint = VelxColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            // Expanded Floating Action Bar with 4 unmistakably clear actions + resolution quick switcher
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp, start = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VelxColors.OverlayBg)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Keyboard
                    FloatingActionItem(
                        icon = Icons.Outlined.Keyboard,
                        label = "Keyboard",
                        tint = if (showExtraKeysBar) VelxColors.ButtonPrimaryFg else VelxColors.TextPrimary,
                        bgColor = if (showExtraKeysBar) VelxColors.ButtonPrimaryBg else VelxColors.Surface,
                        onClick = {
                            fabExpanded = false
                            onToggleKeyboard()
                        }
                    )

                    // 2. Mode Input (Sentuh / Mouse)
                    FloatingActionItem(
                        icon = if (inputMode == InputMode.TOUCH) Icons.Outlined.TouchApp else Icons.Outlined.Mouse,
                        label = inputMode.label,
                        tint = VelxColors.TextPrimary,
                        bgColor = VelxColors.Surface,
                        onClick = {
                            onToggleInputMode()
                        }
                    )

                    // 3. Orientasi / Zoom Reset
                    FloatingActionItem(
                        icon = Icons.Outlined.FitScreen,
                        label = "Reset",
                        tint = VelxColors.TextPrimary,
                        bgColor = VelxColors.Surface,
                        onClick = {
                            onResetView()
                            fabExpanded = false
                        }
                    )

                    // 4. Putus (Red)
                    FloatingActionItem(
                        icon = Icons.Outlined.PowerSettingsNew,
                        label = "Putus",
                        tint = Color.White,
                        bgColor = VelxColors.StatusError,
                        borderColor = VelxColors.StatusError,
                        onClick = onDisconnect
                    )

                    // Collapse button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(VelxColors.Surface)
                            .border(1.dp, VelxColors.Border, RoundedCornerShape(8.dp))
                            .clickable { fabExpanded = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup",
                            tint = VelxColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Compact Resolution Preset Row (Native / 720p / 1080p)
                Row(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Resolusi",
                        color = VelxColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(2.dp))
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
                                    fabExpanded = false
                                }
                                .padding(horizontal = 10.dp),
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
        }

        // 3. Extra Keys Bar directly above Android Keyboard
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

        // 4. Connecting / Error State Overlay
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
private fun FloatingActionItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    bgColor: Color,
    borderColor: Color = VelxColors.Border,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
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
