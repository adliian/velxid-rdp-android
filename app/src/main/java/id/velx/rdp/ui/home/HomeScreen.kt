package id.velx.rdp.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.velx.rdp.model.AppSettings
import id.velx.rdp.model.ConnectionProfile
import id.velx.rdp.model.HostParseResult
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.model.ResolutionPreset
import id.velx.rdp.ui.theme.VelxColors
import id.velx.rdp.util.HostParser
import java.util.Locale

@Composable
fun HomeScreen(
    initialHost: String,
    initialUsername: String,
    initialInputMode: InputMode,
    initialPerformanceMode: PerformanceMode,
    appSettings: AppSettings,
    activeSessionEndpoint: String?,
    profiles: List<ConnectionProfile>,
    onResumeActiveSession: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onConnect: (
        rawHost: String,
        host: String,
        port: Int,
        username: String,
        password: String,
        inputMode: InputMode,
        performanceMode: PerformanceMode,
        saveProfile: Boolean,
        profileName: String
    ) -> Unit,
    onConnectSavedProfile: (ConnectionProfile) -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    var hostInput by remember { mutableStateOf(initialHost) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var inputMode by remember { mutableStateOf(initialInputMode) }
    var performanceMode by remember { mutableStateOf(initialPerformanceMode) }
    var saveProfile by remember { mutableStateOf(false) }
    var profileName by remember { mutableStateOf("") }
    var hostError by remember { mutableStateOf<String?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val parsedPreview = remember(hostInput) {
        if (hostInput.isBlank()) null else HostParser.parse(hostInput)
    }

    fun submitConnect() {
        when (val result = HostParser.parse(hostInput)) {
            is HostParseResult.Invalid -> {
                hostError = result.error
            }
            is HostParseResult.Valid -> {
                hostError = null
                onConnect(
                    hostInput.trim(),
                    result.endpoint.host,
                    result.endpoint.port,
                    username.trim(),
                    password,
                    inputMode,
                    performanceMode,
                    saveProfile,
                    profileName.trim()
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VelxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Minimal Header with VELXID brand mark + Settings trigger
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "VELXID RDP",
                    color = VelxColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(VelxColors.Surface)
                        .border(1.dp, VelxColors.Border, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "VELXID",
                        color = VelxColors.TextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(VelxColors.Surface)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(10.dp))
                    .clickable { showSettingsDialog = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Pengaturan",
                    tint = VelxColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Active Background Session Resume Banner (1-tap return without reconnecting)
        if (!activeSessionEndpoint.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(VelxColors.Surface)
                    .border(1.dp, VelxColors.StatusConnected, RoundedCornerShape(10.dp))
                    .clickable(onClick = onResumeActiveSession)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(VelxColors.StatusConnected)
                    )
                    Column {
                        Text(
                            text = "Sesi RDP Aktif",
                            color = VelxColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeSessionEndpoint,
                            color = VelxColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VelxColors.StatusConnected)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Lanjutkan",
                        color = VelxColors.ButtonPrimaryFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Quick Connect Form Container
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(VelxColors.Surface)
                .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Host / Konektor
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FieldLabel("Host / Konektor")
                    if (parsedPreview is HostParseResult.Valid) {
                        Text(
                            text = parsedPreview.endpoint.displayAddress(),
                            color = VelxColors.StatusConnected,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                VelxTextField(
                    value = hostInput,
                    onValueChange = {
                        hostInput = it
                        if (hostError != null) hostError = null
                    },
                    placeholder = "192.168.1.10 / 0.tcp.ap.ngrok.io:12345",
                    isError = hostError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    )
                )
                if (hostError != null) {
                    Text(
                        text = hostError!!,
                        color = VelxColors.StatusError,
                        fontSize = 12.sp
                    )
                }
            }

            // Username
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("Username")
                VelxTextField(
                    value = username,
                    onValueChange = { username = it },
                    placeholder = "",
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    )
                )
            }

            // Password
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("Password")
                VelxTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "Password",
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            submitConnect()
                        }
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (passwordVisible) "Sembunyikan" else "Tampilkan",
                                tint = VelxColors.TextSecondary
                            )
                        }
                    }
                )
            }

            // Mode Input Awal
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("Mode Input")
                SegmentedToggle(
                    leftLabel = InputMode.TOUCH.label,
                    rightLabel = InputMode.MOUSE.label,
                    isLeftSelected = inputMode == InputMode.TOUCH,
                    onSelectLeft = { inputMode = InputMode.TOUCH },
                    onSelectRight = { inputMode = InputMode.MOUSE }
                )
            }

            // Mode Performa
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("Mode Performa")
                SegmentedToggle(
                    leftLabel = PerformanceMode.STANDARD.label,
                    rightLabel = PerformanceMode.GAME_FAST.label,
                    isLeftSelected = performanceMode == PerformanceMode.STANDARD,
                    onSelectLeft = { performanceMode = PerformanceMode.STANDARD },
                    onSelectRight = { performanceMode = PerformanceMode.GAME_FAST }
                )
            }

            // Save Profile Checkbox + Optional Name
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { saveProfile = !saveProfile },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = saveProfile,
                        onCheckedChange = { saveProfile = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = VelxColors.ButtonPrimaryBg,
                            uncheckedColor = VelxColors.BorderFocused,
                            checkmarkColor = VelxColors.ButtonPrimaryFg
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Simpan profil",
                        color = VelxColors.TextPrimary,
                        fontSize = 14.sp
                    )
                }

                if (saveProfile) {
                    VelxTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        placeholder = "Nama Profil (opsional)",
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                submitConnect()
                            }
                        )
                    )
                }
            }

            // Primary Action Button: KONEK
            Button(
                onClick = {
                    focusManager.clearFocus()
                    submitConnect()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VelxColors.ButtonPrimaryBg,
                    contentColor = VelxColors.ButtonPrimaryFg
                )
            ) {
                Text(
                    text = "KONEK",
                    color = VelxColors.ButtonPrimaryFg,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
        }

        // Saved Profiles List (only shown when non-empty)
        if (profiles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "PROFIL TERSIMPAN",
                color = VelxColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VelxColors.Surface)
                    .border(1.dp, VelxColors.Border, RoundedCornerShape(12.dp))
            ) {
                profiles.forEachIndexed { index, profile ->
                    SavedProfileRow(
                        profile = profile,
                        onFillForm = {
                            hostInput = profile.rawHostInput.ifBlank {
                                if (profile.host.contains(':')) "[${profile.host}]:${profile.port}" else "${profile.host}:${profile.port}"
                            }
                            username = profile.username
                            password = profile.password
                            inputMode = profile.inputMode
                            performanceMode = profile.performanceMode
                            profileName = profile.name
                            hostError = null
                        },
                        onQuickConnect = { onConnectSavedProfile(profile) },
                        onDelete = { onDeleteProfile(profile.id) }
                    )
                    if (index < profiles.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = VelxColors.Border)
                    }
                }
            }
        }

        // Clean VELXID Brand Watermark Footer
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VELXID RDP  •  POWERED BY VELXID",
                color = Color(0xFF3F3F46),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp
            )
        }
    }

    if (showSettingsDialog) {
        SettingsDialog(
            settings = appSettings,
            onUpdate = onUpdateSettings,
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun SettingsDialog(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(VelxColors.Surface)
                .border(1.dp, VelxColors.Border, RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pengaturan",
                    color = VelxColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Tutup",
                        tint = VelxColors.TextSecondary
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = VelxColors.Border)

            // 1. Mouse Sensitivity Slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kecepatan Mouse",
                        color = VelxColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = String.format(Locale.US, "%.1fx", settings.mouseSensitivity),
                        color = VelxColors.TextSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = settings.mouseSensitivity,
                    onValueChange = { onUpdate(settings.copy(mouseSensitivity = it)) },
                    valueRange = 0.4f..2.0f,
                    steps = 15,
                    colors = SliderDefaults.colors(
                        thumbColor = VelxColors.ButtonPrimaryBg,
                        activeTrackColor = VelxColors.ButtonPrimaryBg,
                        inactiveTrackColor = VelxColors.Border
                    )
                )
            }

            // 2. Natural Touch Scroll
            SettingsToggleRow(
                title = "Scroll Natural (Sentuh)",
                subtitle = "Geser 1 jari untuk scroll, ketuk 2x+tahan untuk drag",
                checked = settings.naturalTouchScroll,
                onCheckedChange = { onUpdate(settings.copy(naturalTouchScroll = it)) }
            )

            // 3. Auto-Keyboard in Touch Mode (OFF by default)
            SettingsToggleRow(
                title = "Auto-Keyboard (Sentuh)",
                subtitle = "Buka keyboard otomatis saat tap kolom teks (I-Beam)",
                checked = settings.autoKeyboardInTouch,
                onCheckedChange = { onUpdate(settings.copy(autoKeyboardInTouch = it)) }
            )

            // 4. Default Resolution Preset
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Resolusi Default",
                    color = VelxColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VelxColors.Background)
                        .border(1.dp, VelxColors.Border, RoundedCornerShape(8.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ResolutionPreset.entries.forEach { preset ->
                        val selected = preset == settings.defaultResolution
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) VelxColors.ButtonPrimaryBg else VelxColors.Background)
                                .clickable { onUpdate(settings.copy(defaultResolution = preset)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.label,
                                color = if (selected) VelxColors.ButtonPrimaryFg else VelxColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = VelxColors.Border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VELXID RDP v1.0.0",
                    color = VelxColors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VelxColors.ButtonPrimaryBg,
                        contentColor = VelxColors.ButtonPrimaryFg
                    )
                ) {
                    Text(
                        text = "Selesai",
                        color = VelxColors.ButtonPrimaryFg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = VelxColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = VelxColors.TextSecondary,
                fontSize = 11.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VelxColors.ButtonPrimaryFg,
                checkedTrackColor = VelxColors.ButtonPrimaryBg,
                uncheckedThumbColor = VelxColors.TextSecondary,
                uncheckedTrackColor = VelxColors.Background,
                uncheckedBorderColor = VelxColors.Border
            )
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        color = VelxColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun VelxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        singleLine = true,
        isError = isError,
        placeholder = {
            if (placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = VelxColors.TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingIcon,
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = VelxColors.Background,
            unfocusedContainerColor = VelxColors.Background,
            focusedBorderColor = VelxColors.BorderFocused,
            unfocusedBorderColor = VelxColors.Border,
            errorBorderColor = VelxColors.StatusError,
            focusedTextColor = VelxColors.TextPrimary,
            unfocusedTextColor = VelxColors.TextPrimary,
            cursorColor = VelxColors.TextPrimary
        )
    )
}

@Composable
private fun SegmentedToggle(
    leftLabel: String,
    rightLabel: String,
    isLeftSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(VelxColors.Background)
            .border(1.dp, VelxColors.Border, RoundedCornerShape(8.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        SegmentItem(
            label = leftLabel,
            selected = isLeftSelected,
            onClick = onSelectLeft,
            modifier = Modifier.weight(1f)
        )
        SegmentItem(
            label = rightLabel,
            selected = !isLeftSelected,
            onClick = onSelectRight,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SegmentItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) VelxColors.ButtonPrimaryBg else VelxColors.Background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) VelxColors.ButtonPrimaryFg else VelxColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SavedProfileRow(
    profile: ConnectionProfile,
    onFillForm: () -> Unit,
    onQuickConnect: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onFillForm)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = profile.displayTitle(),
                color = VelxColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = profile.displaySubtitle(),
                color = VelxColors.TextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            onClick = onQuickConnect,
            shape = RoundedCornerShape(8.dp),
            color = VelxColors.ButtonPrimaryBg,
            contentColor = VelxColors.ButtonPrimaryFg,
            border = BorderStroke(1.dp, VelxColors.ButtonPrimaryBg),
            modifier = Modifier.height(40.dp)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Konek",
                    color = VelxColors.ButtonPrimaryFg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = "Hapus",
                tint = VelxColors.TextSecondary
            )
        }
    }
}
