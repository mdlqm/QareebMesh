package com.qareeb.mesh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qareeb.mesh.ui.PermissionsHelper
import com.qareeb.mesh.ui.QareebViewModel
import com.qareeb.mesh.ui.screens.ChatScreen
import com.qareeb.mesh.ui.screens.OnboardingScreen
import com.qareeb.mesh.ui.screens.RadarScreen
import com.qareeb.mesh.ui.screens.SettingsDialog
import com.qareeb.mesh.ui.theme.QareebTheme

class MainActivity : ComponentActivity() {
    private val viewModel: QareebViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            QareebTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val context = LocalContext.current
                    val identity by viewModel.identity.collectAsStateWithLifecycle()
                    val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
                    val peers by viewModel.peers.collectAsStateWithLifecycle()
                    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
                    val selectedChatId by viewModel.selectedChatId.collectAsStateWithLifecycle()
                    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
                    val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()

                    var hasCorePermissions by remember {
                        mutableStateOf(PermissionsHelper.hasMeshCorePermissions(context))
                    }
                    var hasAudioPermission by remember {
                        mutableStateOf(PermissionsHelper.hasAudioPermission(context))
                    }

                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestMultiplePermissions()
                    ) {
                        hasCorePermissions = PermissionsHelper.hasMeshCorePermissions(context)
                        hasAudioPermission = PermissionsHelper.hasAudioPermission(context)
                        if (hasCorePermissions) {
                            viewModel.startMeshService()
                        }
                    }

                    if (!identity.onboardingComplete) {
                        OnboardingScreen(
                            suggestedName = identity.nickname,
                            onContinue = { chosenName ->
                                viewModel.saveNickname(chosenName)
                                if (PermissionsHelper.hasMeshCorePermissions(context)) {
                                    viewModel.startMeshService()
                                } else {
                                    permissionLauncher.launch(PermissionsHelper.requiredMeshPermissions())
                                }
                            }
                        )
                    } else if (selectedChatId != null) {
                        BackHandler { viewModel.closeChat() }
                        val chatPeer = peers.firstOrNull { it.deviceId == selectedChatId }
                        ChatScreen(
                            chatId = selectedChatId!!,
                            peer = chatPeer,
                            messages = activeMessages,
                            audioState = audioState,
                            autoPlayWalkieTalkie = identity.autoPlayWalkieTalkie,
                            hasAudioPermission = hasAudioPermission,
                            onRequestAudioPermission = {
                                permissionLauncher.launch(PermissionsHelper.requiredMeshPermissions())
                            },
                            onToggleAutoPlay = { viewModel.updateAutoPlay(it) },
                            onBack = { viewModel.closeChat() },
                            onSendText = { viewModel.sendText(it) },
                            onStartPtt = { viewModel.startPttRecording() },
                            onFinishPtt = { viewModel.finishAndSendPtt() },
                            onCancelPtt = { viewModel.cancelPttRecording() },
                            onPlayVoice = { viewModel.togglePlayVoice(it) }
                        )
                    } else {
                        RadarScreen(
                            identity = identity,
                            runtimeState = runtimeState,
                            peers = peers,
                            hasCorePermissions = hasCorePermissions,
                            onRequestPermissions = {
                                permissionLauncher.launch(PermissionsHelper.requiredMeshPermissions())
                            },
                            onToggleMesh = { start ->
                                if (start) viewModel.startMeshService() else viewModel.stopMeshService()
                            },
                            onOpenChat = { viewModel.openChat(it) },
                            onOpenSettings = { viewModel.openSettings() }
                        )
                    }

                    if (showSettings) {
                        SettingsDialog(
                            identity = identity,
                            onSaveNickname = { viewModel.saveNickname(it) },
                            onUpdateMaxHops = { viewModel.updateMaxHops(it) },
                            onUpdateAutoPlay = { viewModel.updateAutoPlay(it) },
                            onClearHistory = { viewModel.clearAllHistory() },
                            onDismiss = { viewModel.closeSettings() }
                        )
                    }
                }
            }
        }
    }
}
