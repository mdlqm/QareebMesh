package com.qareeb.mesh.data

object MessageContentType {
    const val TEXT = "TEXT"
    const val VOICE = "VOICE"
}

object DeliveryStatus {
    const val PENDING = "PENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val FAILED = "FAILED"
}

data class PeerEntity(
    val deviceId: String,
    val nickname: String,
    val publicKeyBase64: String,
    val isConnectedDirect: Boolean,
    val hopDistance: Int,
    val lastSeenAt: Long,
    val unreadCount: Int = 0
)

data class MessageEntity(
    val id: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val targetId: String,
    val contentType: String,
    val textContent: String,
    val audioFilePath: String?,
    val durationMs: Long,
    val isEncrypted: Boolean,
    val isOutgoing: Boolean,
    val status: String,
    val hopCount: Int,
    val timestamp: Long
)
