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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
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
import androidx.compose.material3.Surface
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
import id.velx.rdp.model.ConnectionProfile
import id.velx.rdp.model.HostParseResult
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.ui.theme.VelxColors
import id.velx.rdp.util.HostParser

@Composable
fun HomeScreen(
    initialHost: String,
    initialUsername: String,
    initialInputMode: InputMode,
    initialPerformanceMode: PerformanceMode,
    profiles: List<ConnectionProfile>,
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
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        // Minimal Header
        Text(
            text = "VELXID RDP",
            color = VelxColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(18.dp))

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
                    placeholder = "Administrator / root",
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

        Spacer(modifier = Modifier.height(16.dp))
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
            Text(
                text = placeholder,
                color = VelxColors.TextSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
