package com.qareeb.mesh.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qareeb.mesh.QareebApp
import com.qareeb.mesh.audio.AudioEngineState
import com.qareeb.mesh.crypto.LocalIdentity
import com.qareeb.mesh.data.MessageEntity
import com.qareeb.mesh.data.PeerEntity
import com.qareeb.mesh.service.MeshRuntimeState
import com.qareeb.mesh.service.NearbyMeshService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class QareebViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as QareebApp
    private val repo = app.meshRepository
    private val audioEngine = app.audioEngine

    val identity: StateFlow<LocalIdentity> = repo.identity
    val runtimeState: StateFlow<MeshRuntimeState> = repo.runtimeState
    val audioState: StateFlow<AudioEngineState> = audioEngine.state

    val peers: StateFlow<List<PeerEntity>> = repo.peers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    val activeMessages: StateFlow<List<MessageEntity>> = _selectedChatId
        .flatMapLatest { chatId ->
            if (chatId == null) flowOf(emptyList()) else repo.observeMessages(chatId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    fun startMeshService() {
        NearbyMeshService.start(app)
    }

    fun stopMeshService() {
        NearbyMeshService.stop(app)
    }

    fun openChat(chatId: String) {
        _selectedChatId.value = chatId
        repo.setActiveChat(chatId)
    }

    fun closeChat() {
        audioEngine.cancelRecording()
        audioEngine.stopPlayback()
        _selectedChatId.value = null
        repo.setActiveChat(null)
    }

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun saveNickname(nickname: String) {
        repo.identityStore.updateNickname(nickname)
        repo.broadcastIdentityUpdate()
    }

    fun updateMaxHops(hops: Int) {
        repo.identityStore.updateMaxHops(hops)
    }

    fun updateAutoPlay(enabled: Boolean) {
        repo.identityStore.updateAutoPlayWalkieTalkie(enabled)
    }

    fun sendText(text: String) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repo.sendTextMessage(chatId, text)
        }
    }

    fun startPttRecording() {
        audioEngine.startRecording(
            onMaxDurationReached = { finishAndSendPtt() }
        )
    }

    fun finishAndSendPtt() {
        val chatId = _selectedChatId.value ?: run {
            audioEngine.cancelRecording()
            return
        }
        val clip = audioEngine.stopRecording() ?: return
        viewModelScope.launch {
            repo.sendVoiceMessage(chatId, clip)
        }
    }

    fun cancelPttRecording() {
        audioEngine.cancelRecording()
    }

    fun togglePlayVoice(message: MessageEntity) {
        val path = message.audioFilePath ?: return
        audioEngine.playVoiceFile(path, message.id)
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repo.clearAllHistory()
        }
    }

    fun clearCurrentChat() {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            repo.clearChatHistory(chatId)
        }
    }
}
