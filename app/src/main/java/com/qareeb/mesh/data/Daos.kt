package com.qareeb.mesh.data

import kotlinx.coroutines.flow.Flow

interface PeerDao {
    fun observePeers(): Flow<List<PeerEntity>>
    suspend fun getPeer(deviceId: String): PeerEntity?
    suspend fun upsertPeer(peer: PeerEntity)
    suspend fun setDirectConnection(deviceId: String, connected: Boolean)
    suspend fun markAllDisconnected()
    suspend fun incrementUnread(deviceId: String)
    suspend fun clearUnread(deviceId: String)
    suspend fun deleteAll()
}

interface MessageDao {
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>
    suspend fun getPendingOutgoing(status: String = DeliveryStatus.PENDING): List<MessageEntity>
    suspend fun insertMessage(message: MessageEntity)
    suspend fun updateStatus(messageId: String, status: String)
    suspend fun clearChat(chatId: String)
    suspend fun deleteAll()
}
