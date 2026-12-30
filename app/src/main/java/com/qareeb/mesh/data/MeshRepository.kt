package com.qareeb.mesh.data

import android.content.Context
import com.qareeb.mesh.audio.PttAudioEngine
import com.qareeb.mesh.audio.RecordedVoiceClip
import com.qareeb.mesh.crypto.CryptoManager
import com.qareeb.mesh.crypto.IdentityStore
import com.qareeb.mesh.crypto.LocalIdentity
import com.qareeb.mesh.mesh.MeshConstants
import com.qareeb.mesh.mesh.MeshJson
import com.qareeb.mesh.mesh.MeshPacket
import com.qareeb.mesh.mesh.MeshRouter
import com.qareeb.mesh.mesh.PacketType
import com.qareeb.mesh.mesh.VoiceFrameCodec
import com.qareeb.mesh.service.MeshRuntimeState
import com.qareeb.mesh.service.MeshTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MeshRepository(
    private val context: Context,
    private val database: QareebDatabase,
    val identityStore: IdentityStore,
    val audioEngine: PttAudioEngine,
    val router: MeshRouter = MeshRouter()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peerDao = database.peerDao()
    private val messageDao = database.messageDao()
    private val frameCacheDir = File(context.cacheDir, "mesh_frames").apply { mkdirs() }

    @Volatile
    private var transport: MeshTransport? = null

    private val _runtimeState = MutableStateFlow(MeshRuntimeState())
    val runtimeState: StateFlow<MeshRuntimeState> = _runtimeState.asStateFlow()

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    val identity: StateFlow<LocalIdentity> = identityStore.identity
    val peers: Flow<List<PeerEntity>> = peerDao.observePeers()

    fun observeMessages(chatId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessages(chatId)

    fun setActiveChat(chatId: String?) {
        _activeChatId.value = chatId
        if (chatId != null && chatId != MeshConstants.PUBLIC_ROOM_ID) {
            scope.launch { peerDao.clearUnread(chatId) }
        }
    }

    fun attachTransport(meshTransport: MeshTransport?) {
        transport = meshTransport
        if (meshTransport == null) {
            scope.launch { peerDao.markAllDisconnected() }
        }
    }

    fun updateRuntimeState(state: MeshRuntimeState) {
        _runtimeState.value = state
    }

    fun onEndpointConnected(endpointId: String) {
        scope.launch {
            sendHelloToEndpoint(endpointId)
            flushPendingMessages()
        }
    }

    fun onEndpointDisconnected(endpointId: String) {
        val deviceId = router.unregisterEndpoint(endpointId) ?: return
        scope.launch {
            peerDao.setDirectConnection(deviceId, connected = false)
        }
    }

    fun broadcastIdentityUpdate() {
        scope.launch {
            val id = identity.value
            val hello = MeshPacket(
                type = PacketType.HELLO,
                senderId = id.deviceId,
                senderName = id.nickname,
                senderPublicKey = id.publicKeyBase64,
                targetId = MeshConstants.PUBLIC_ROOM_ID,
                ttl = MeshConstants.HELLO_TTL
            )
            router.markOutboundPacketSeen(hello.id)
            transport?.sendBytesToAll(MeshJson.encodePacket(hello))
        }
    }

    suspend fun sendTextMessage(chatId: String, rawText: String): Boolean = withContext(Dispatchers.IO) {
        val text = rawText.trim()
        if (text.isEmpty()) return@withContext false

        val id = identity.value
        val isPrivate = chatId != MeshConstants.PUBLIC_ROOM_ID
        val peer = if (isPrivate) peerDao.getPeer(chatId) else null

        val wirePayload: String
        val isEncrypted: Boolean
        if (isPrivate) {
            if (peer == null || peer.publicKeyBase64.isBlank()) {
                return@withContext false
            }
            wirePayload = CryptoManager.encryptText(
                plaintext = text,
                myPrivateKeyBase64 = id.privateKeyBase64,
                peerPublicKeyBase64 = peer.publicKeyBase64
            )
            isEncrypted = true
        } else {
            wirePayload = text
            isEncrypted = false
        }

        val packet = MeshPacket(
            id = UUID.randomUUID().toString(),
            type = PacketType.TEXT,
            senderId = id.deviceId,
            senderName = id.nickname,
            senderPublicKey = id.publicKeyBase64,
            targetId = chatId,
            payload = wirePayload,
            encrypted = isEncrypted,
            ttl = id.maxHops,
            hopCount = 0
        )
        router.markOutboundPacketSeen(packet.id)

        val dispatched = dispatchBytesPacket(packet)
        val initialStatus = if (dispatched) DeliveryStatus.SENT else DeliveryStatus.PENDING

        messageDao.insertMessage(
            MessageEntity(
                id = packet.id,
                chatId = chatId,
                senderId = id.deviceId,
                senderName = id.nickname,
                targetId = chatId,
                contentType = MessageContentType.TEXT,
                textContent = text,
                audioFilePath = null,
                durationMs = 0L,
                isEncrypted = isEncrypted,
                isOutgoing = true,
                status = initialStatus,
                hopCount = 0,
                timestamp = packet.timestamp
            )
        )
        true
    }

    suspend fun sendVoiceMessage(chatId: String, clip: RecordedVoiceClip): Boolean =
        withContext(Dispatchers.IO) {
            val id = identity.value
            val isPrivate = chatId != MeshConstants.PUBLIC_ROOM_ID
            val peer = if (isPrivate) peerDao.getPeer(chatId) else null

            val rawAudioBytes = runCatching { clip.file.readBytes() }.getOrNull() ?: return@withContext false
            val wireAudioBytes: ByteArray
            val isEncrypted: Boolean

            if (isPrivate) {
                if (peer == null || peer.publicKeyBase64.isBlank()) {
                    return@withContext false
                }
                wireAudioBytes = CryptoManager.encryptBytes(
                    plainBytes = rawAudioBytes,
                    myPrivateKeyBase64 = id.privateKeyBase64,
                    peerPublicKeyBase64 = peer.publicKeyBase64
                )
                isEncrypted = true
            } else {
                wireAudioBytes = rawAudioBytes
                isEncrypted = false
            }

            val packet = MeshPacket(
                id = UUID.randomUUID().toString(),
                type = PacketType.VOICE,
                senderId = id.deviceId,
                senderName = id.nickname,
                senderPublicKey = id.publicKeyBase64,
                targetId = chatId,
                payload = "",
                encrypted = isEncrypted,
                ttl = id.maxHops,
                hopCount = 0,
                durationMs = clip.durationMs
            )
            router.markOutboundPacketSeen(packet.id)

            val frameFile = File(frameCacheDir, "tx_${packet.id}.qrbv")
            frameFile.writeBytes(VoiceFrameCodec.encode(packet, wireAudioBytes))

            val dispatched = dispatchVoiceFrameFile(packet, frameFile)
            val status = if (dispatched) DeliveryStatus.SENT else DeliveryStatus.PENDING

            messageDao.insertMessage(
                MessageEntity(
                    id = packet.id,
                    chatId = chatId,
                    senderId = id.deviceId,
                    senderName = id.nickname,
                    targetId = chatId,
                    contentType = MessageContentType.VOICE,
                    textContent = "",
                    audioFilePath = clip.file.absolutePath,
                    durationMs = clip.durationMs,
                    isEncrypted = isEncrypted,
                    isOutgoing = true,
                    status = status,
                    hopCount = 0,
                    timestamp = packet.timestamp
                )
            )
            true
        }

    fun onIncomingBytesPacket(rawBytes: ByteArray, fromEndpointId: String) {
        scope.launch {
            val packet = runCatching { MeshJson.decodePacket(rawBytes) }.getOrNull() ?: return@launch
            val id = identity.value
            val decision = router.routeIncoming(packet, fromEndpointId, id.deviceId)
            if (decision.isDuplicate) return@launch

            // Register/refresh sender peer metadata whenever a valid packet arrives.
            if (packet.senderId.isNotBlank() && packet.senderPublicKey.isNotBlank()) {
                upsertDiscoveredPeer(packet)
            }

            if (decision.deliverLocally) {
                when (packet.type) {
                    PacketType.HELLO -> {
                        // Peer already upserted above; flush any pending messages waiting for them.
                        flushPendingMessages()
                    }

                    PacketType.TEXT -> {
                        handleIncomingText(packet, id)
                    }

                    PacketType.ACK -> {
                        val ackId = packet.ackMessageId
                        if (!ackId.isNullOrBlank()) {
                            messageDao.updateStatus(ackId, DeliveryStatus.DELIVERED)
                        }
                    }

                    PacketType.VOICE -> Unit // Voice packets arrive via FILE payload
                }
            }

            if (decision.shouldSendAck) {
                sendAck(packet, id)
            }

            decision.relayPacket?.let { relay ->
                transport?.sendBytesToAll(
                    bytes = MeshJson.encodePacket(relay),
                    excludeEndpointId = decision.excludeEndpointId
                )
            }
        }
    }

    fun onIncomingVoiceFrameBytes(frameBytes: ByteArray, fromEndpointId: String) {
        scope.launch {
            val frame = runCatching { VoiceFrameCodec.decode(frameBytes) }.getOrNull() ?: return@launch
            val packet = frame.header
            if (packet.type != PacketType.VOICE) return@launch

            val id = identity.value
            val decision = router.routeIncoming(packet, fromEndpointId, id.deviceId)
            if (decision.isDuplicate) return@launch

            if (packet.senderId.isNotBlank() && packet.senderPublicKey.isNotBlank()) {
                upsertDiscoveredPeer(packet)
            }

            if (decision.deliverLocally) {
                val plainAudio = if (packet.encrypted) {
                    runCatching {
                        CryptoManager.decryptBytes(
                            cipherWithIv = frame.audioBytes,
                            myPrivateKeyBase64 = id.privateKeyBase64,
                            peerPublicKeyBase64 = packet.senderPublicKey
                        )
                    }.getOrNull()
                } else {
                    frame.audioBytes
                }

                if (plainAudio != null && plainAudio.isNotEmpty()) {
                    val audioFile = audioEngine.createIncomingAudioFile(packet.id)
                    audioFile.writeBytes(plainAudio)

                    val chatId = if (packet.targetId == MeshConstants.PUBLIC_ROOM_ID) {
                        MeshConstants.PUBLIC_ROOM_ID
                    } else {
                        packet.senderId
                    }

                    messageDao.insertMessage(
                        MessageEntity(
                            id = packet.id,
                            chatId = chatId,
                            senderId = packet.senderId,
                            senderName = packet.senderName,
                            targetId = packet.targetId,
                            contentType = MessageContentType.VOICE,
                            textContent = "",
                            audioFilePath = audioFile.absolutePath,
                            durationMs = packet.durationMs,
                            isEncrypted = packet.encrypted,
                            isOutgoing = false,
                            status = DeliveryStatus.DELIVERED,
                            hopCount = packet.hopCount,
                            timestamp = packet.timestamp
                        )
                    )

                    if (chatId != MeshConstants.PUBLIC_ROOM_ID && _activeChatId.value != chatId) {
                        peerDao.incrementUnread(chatId)
                    }

                    if (id.autoPlayWalkieTalkie) {
                        withContext(Dispatchers.Main) {
                            audioEngine.playVoiceFile(audioFile.absolutePath, packet.id)
                        }
                    }
                }
            }

            if (decision.shouldSendAck) {
                sendAck(packet, id)
            }

            decision.relayPacket?.let { relay ->
                val relayFile = File(frameCacheDir, "relay_${relay.id}.qrbv")
                relayFile.writeBytes(VoiceFrameCodec.encode(relay, frame.audioBytes))
                transport?.sendFileToAll(
                    file = relayFile,
                    excludeEndpointId = decision.excludeEndpointId
                )
            }
        }
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        messageDao.deleteAll()
        frameCacheDir.listFiles()?.forEach { it.delete() }
    }

    suspend fun clearChatHistory(chatId: String) = withContext(Dispatchers.IO) {
        messageDao.clearChat(chatId)
    }

    private suspend fun upsertDiscoveredPeer(packet: MeshPacket) {
        val existing = peerDao.getPeer(packet.senderId)
        val isDirect = packet.hopCount == 0 ||
            router.getDirectEndpointForDevice(packet.senderId) != null
        peerDao.upsertPeer(
            PeerEntity(
                deviceId = packet.senderId,
                nickname = packet.senderName.ifBlank { existing?.nickname ?: "جهاز قريب" },
                publicKeyBase64 = packet.senderPublicKey,
                isConnectedDirect = isDirect,
                hopDistance = if (isDirect) 0 else packet.hopCount,
                lastSeenAt = System.currentTimeMillis(),
                unreadCount = existing?.unreadCount ?: 0
            )
        )
    }

    private suspend fun handleIncomingText(packet: MeshPacket, id: LocalIdentity) {
        val plainText = if (packet.encrypted) {
            runCatching {
                CryptoManager.decryptText(
                    cipherBase64 = packet.payload,
                    myPrivateKeyBase64 = id.privateKeyBase64,
                    peerPublicKeyBase64 = packet.senderPublicKey
                )
            }.getOrElse { "🔒 تعذر فك تشفير الرسالة" }
        } else {
            packet.payload
        }

        val chatId = if (packet.targetId == MeshConstants.PUBLIC_ROOM_ID) {
            MeshConstants.PUBLIC_ROOM_ID
        } else {
            packet.senderId
        }

        messageDao.insertMessage(
            MessageEntity(
                id = packet.id,
                chatId = chatId,
                senderId = packet.senderId,
                senderName = packet.senderName,
                targetId = packet.targetId,
                contentType = MessageContentType.TEXT,
                textContent = plainText,
                audioFilePath = null,
                durationMs = 0L,
                isEncrypted = packet.encrypted,
                isOutgoing = false,
                status = DeliveryStatus.DELIVERED,
                hopCount = packet.hopCount,
                timestamp = packet.timestamp
            )
        )

        if (chatId != MeshConstants.PUBLIC_ROOM_ID && _activeChatId.value != chatId) {
            peerDao.incrementUnread(chatId)
        }
    }

    private fun sendHelloToEndpoint(endpointId: String) {
        val id = identity.value
        val hello = MeshPacket(
            type = PacketType.HELLO,
            senderId = id.deviceId,
            senderName = id.nickname,
            senderPublicKey = id.publicKeyBase64,
            targetId = MeshConstants.PUBLIC_ROOM_ID,
            ttl = MeshConstants.HELLO_TTL
        )
        router.markOutboundPacketSeen(hello.id)
        transport?.sendBytesToEndpoint(endpointId, MeshJson.encodePacket(hello))
    }

    private fun sendAck(original: MeshPacket, id: LocalIdentity) {
        val ack = MeshPacket(
            type = PacketType.ACK,
            senderId = id.deviceId,
            senderName = id.nickname,
            senderPublicKey = id.publicKeyBase64,
            targetId = original.senderId,
            ackMessageId = original.id,
            ttl = id.maxHops
        )
        router.markOutboundPacketSeen(ack.id)
        dispatchBytesPacket(ack)
    }

    private fun dispatchBytesPacket(packet: MeshPacket): Boolean {
        val activeTransport = transport ?: return false
        val encoded = MeshJson.encodePacket(packet)
        if (packet.targetId != MeshConstants.PUBLIC_ROOM_ID) {
            val directEndpoint = router.getDirectEndpointForDevice(packet.targetId)
            if (directEndpoint != null) {
                return activeTransport.sendBytesToEndpoint(directEndpoint, encoded)
            }
        }
        return activeTransport.sendBytesToAll(encoded)
    }

    private fun dispatchVoiceFrameFile(packet: MeshPacket, frameFile: File): Boolean {
        val activeTransport = transport ?: return false
        if (packet.targetId != MeshConstants.PUBLIC_ROOM_ID) {
            val directEndpoint = router.getDirectEndpointForDevice(packet.targetId)
            if (directEndpoint != null) {
                return activeTransport.sendFileToEndpoint(directEndpoint, frameFile)
            }
        }
        return activeTransport.sendFileToAll(frameFile)
    }

    private suspend fun flushPendingMessages() {
        val pending = messageDao.getPendingOutgoing()
        if (pending.isEmpty()) return

        val id = identity.value
        for (msg in pending) {
            if (msg.contentType == MessageContentType.TEXT) {
                val isPrivate = msg.targetId != MeshConstants.PUBLIC_ROOM_ID
                val wirePayload = if (isPrivate) {
                    val peer = peerDao.getPeer(msg.targetId) ?: continue
                    CryptoManager.encryptText(msg.textContent, id.privateKeyBase64, peer.publicKeyBase64)
                } else {
                    msg.textContent
                }
                val packet = MeshPacket(
                    id = msg.id,
                    type = PacketType.TEXT,
                    senderId = id.deviceId,
                    senderName = id.nickname,
                    senderPublicKey = id.publicKeyBase64,
                    targetId = msg.targetId,
                    payload = wirePayload,
                    encrypted = isPrivate,
                    ttl = id.maxHops,
                    timestamp = msg.timestamp
                )
                router.markOutboundPacketSeen(packet.id)
                if (dispatchBytesPacket(packet)) {
                    messageDao.updateStatus(msg.id, DeliveryStatus.SENT)
                }
            } else if (msg.contentType == MessageContentType.VOICE && msg.audioFilePath != null) {
                val audioFile = File(msg.audioFilePath)
                if (!audioFile.exists()) continue
                val isPrivate = msg.targetId != MeshConstants.PUBLIC_ROOM_ID
                val rawBytes = audioFile.readBytes()
                val wireAudio = if (isPrivate) {
                    val peer = peerDao.getPeer(msg.targetId) ?: continue
                    CryptoManager.encryptBytes(rawBytes, id.privateKeyBase64, peer.publicKeyBase64)
                } else {
                    rawBytes
                }
                val packet = MeshPacket(
                    id = msg.id,
                    type = PacketType.VOICE,
                    senderId = id.deviceId,
                    senderName = id.nickname,
                    senderPublicKey = id.publicKeyBase64,
                    targetId = msg.targetId,
                    encrypted = isPrivate,
                    ttl = id.maxHops,
                    timestamp = msg.timestamp,
                    durationMs = msg.durationMs
                )
                router.markOutboundPacketSeen(packet.id)
                val frameFile = File(frameCacheDir, "tx_${packet.id}.qrbv")
                frameFile.writeBytes(VoiceFrameCodec.encode(packet, wireAudio))
                if (dispatchVoiceFrameFile(packet, frameFile)) {
                    messageDao.updateStatus(msg.id, DeliveryStatus.SENT)
                }
            }
        }
    }
}
