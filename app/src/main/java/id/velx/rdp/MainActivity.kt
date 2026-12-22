package id.velx.rdp

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.velx.rdp.data.ProfileRepository
import id.velx.rdp.model.AppSettings
import id.velx.rdp.model.ConnectionProfile
import id.velx.rdp.model.InputMode
import id.velx.rdp.model.PerformanceMode
import id.velx.rdp.service.RdpSessionManager
import id.velx.rdp.ui.home.HomeScreen
import id.velx.rdp.ui.theme.VelxTheme

class MainActivity : ComponentActivity() {

    private lateinit var repository: ProfileRepository
    private val profilesState = mutableStateListOf<ConnectionProfile>()
    private var appSettingsState by mutableStateOf(AppSettings())
    private var activeSessionEndpointState by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = ProfileRepository(this)
        profilesState.addAll(repository.loadProfiles())
        appSettingsState = repository.loadSettings()
        activeSessionEndpointState = if (RdpSessionManager.isSessionAlive()) {
            RdpSessionManager.endpointLabel()
        } else {
            null
        }

        val lastHost = repository.loadLastUsedHost()
        val lastUser = repository.loadLastUsedUser()
        val lastInputMode = repository.loadLastInputMode()
        val lastPerfMode = repository.loadLastPerfMode()

        setContent {
            VelxTheme {
                HomeScreen(
                    initialHost = lastHost,
                    initialUsername = lastUser,
                    initialInputMode = lastInputMode,
                    initialPerformanceMode = lastPerfMode,
                    appSettings = appSettingsState,
                    activeSessionEndpoint = activeSessionEndpointState,
                    profiles = profilesState,
                    onResumeActiveSession = {
                        val intent = Intent(this, RdpSessionActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        }
                        startActivity(intent)
                    },
                    onUpdateSettings = { updated ->
                        appSettingsState = updated
                        repository.saveSettings(updated)
                    },
                    onConnect = { rawHost, host, port, username, password, inputMode, perfMode, shouldSave, profileName ->
                        repository.saveLastUsed(rawHost, username, inputMode, perfMode)
                        if (shouldSave) {
                            val updated = repository.saveProfile(
                                ConnectionProfile(
                                    name = profileName,
                                    rawHostInput = rawHost,
                                    host = host,
                                    port = port,
                                    username = username,
                                    password = password,
                                    inputMode = inputMode,
                                    performanceMode = perfMode
                                )
                            )
                            profilesState.clear()
                            profilesState.addAll(updated)
                        }
                        launchSession(host, port, username, password, inputMode, perfMode)
                    },
                    onConnectSavedProfile = { profile ->
                        repository.saveLastUsed(
                            profile.rawHostInput,
                            profile.username,
                            profile.inputMode,
                            profile.performanceMode
                        )
                        launchSession(
                            host = profile.host,
                            port = profile.port,
                            username = profile.username,
                            password = profile.password,
                            inputMode = profile.inputMode,
                            perfMode = profile.performanceMode
                        )
                    },
                    onDeleteProfile = { id ->
                        val updated = repository.deleteProfile(id)
                        profilesState.clear()
                        profilesState.addAll(updated)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val latest = repository.loadProfiles()
        profilesState.clear()
        profilesState.addAll(latest)
        appSettingsState = repository.loadSettings()
        activeSessionEndpointState = if (RdpSessionManager.isSessionAlive()) {
            RdpSessionManager.endpointLabel()
        } else {
            null
        }
    }

    private fun launchSession(
        host: String,
        port: Int,
        username: String,
        password: String,
        inputMode: InputMode,
        perfMode: PerformanceMode
    ) {
        val intent = Intent(this, RdpSessionActivity::class.java).apply {
            putExtra(RdpSessionActivity.EXTRA_HOST, host)
            putExtra(RdpSessionActivity.EXTRA_PORT, port)
            putExtra(RdpSessionActivity.EXTRA_USERNAME, username)
            putExtra(RdpSessionActivity.EXTRA_PASSWORD, password)
            putExtra(RdpSessionActivity.EXTRA_INPUT_MODE, inputMode.code)
            putExtra(RdpSessionActivity.EXTRA_PERF_MODE, perfMode.code)
        }
        startActivity(intent)
    }
}
