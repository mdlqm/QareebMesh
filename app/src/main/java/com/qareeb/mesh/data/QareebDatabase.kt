package com.qareeb.mesh.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Lightweight, zero-overhead native SQLite persistence layer with reactive Flows.
 */
class QareebDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val lock = Any()
    private val peersState = MutableStateFlow<List<PeerEntity>>(emptyList())
    private val messagesVersion = MutableStateFlow(0L)

    init {
        refreshPeersLocked()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE peers (
                deviceId TEXT PRIMARY KEY NOT NULL,
                nickname TEXT NOT NULL,
                publicKeyBase64 TEXT NOT NULL,
                isConnectedDirect INTEGER NOT NULL,
                hopDistance INTEGER NOT NULL,
                lastSeenAt INTEGER NOT NULL,
                unreadCount INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY NOT NULL,
                chatId TEXT NOT NULL,
                senderId TEXT NOT NULL,
                senderName TEXT NOT NULL,
                targetId TEXT NOT NULL,
                contentType TEXT NOT NULL,
                textContent TEXT NOT NULL,
                audioFilePath TEXT,
                durationMs INTEGER NOT NULL,
                isEncrypted INTEGER NOT NULL,
                isOutgoing INTEGER NOT NULL,
                status TEXT NOT NULL,
                hopCount INTEGER NOT NULL,
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_messages_chat_time ON messages(chatId, timestamp)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS messages")
        db.execSQL("DROP TABLE IF EXISTS peers")
        onCreate(db)
    }

    fun peerDao(): PeerDao = peerDaoImpl
    fun messageDao(): MessageDao = messageDaoImpl

    private val peerDaoImpl = object : PeerDao {
        override fun observePeers(): Flow<List<PeerEntity>> = peersState

        override suspend fun getPeer(deviceId: String): PeerEntity? = synchronized(lock) {
            readableDatabase.rawQuery(
                "SELECT * FROM peers WHERE deviceId = ? LIMIT 1",
                arrayOf(deviceId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.toPeerEntity() else null
            }
        }

        override suspend fun upsertPeer(peer: PeerEntity) = synchronized(lock) {
            val values = ContentValues().apply {
                put("deviceId", peer.deviceId)
                put("nickname", peer.nickname)
                put("publicKeyBase64", peer.publicKeyBase64)
                put("isConnectedDirect", if (peer.isConnectedDirect) 1 else 0)
                put("hopDistance", peer.hopDistance)
                put("lastSeenAt", peer.lastSeenAt)
                put("unreadCount", peer.unreadCount)
            }
            writableDatabase.insertWithOnConflict("peers", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            refreshPeersLocked()
        }

        override suspend fun setDirectConnection(deviceId: String, connected: Boolean) = synchronized(lock) {
            val values = ContentValues().apply {
                put("isConnectedDirect", if (connected) 1 else 0)
            }
            writableDatabase.update("peers", values, "deviceId = ?", arrayOf(deviceId))
            refreshPeersLocked()
        }

        override suspend fun markAllDisconnected() = synchronized(lock) {
            val values = ContentValues().apply { put("isConnectedDirect", 0) }
            writableDatabase.update("peers", values, null, null)
            refreshPeersLocked()
        }

        override suspend fun incrementUnread(deviceId: String) = synchronized(lock) {
            writableDatabase.execSQL(
                "UPDATE peers SET unreadCount = unreadCount + 1 WHERE deviceId = ?",
                arrayOf(deviceId)
            )
            refreshPeersLocked()
        }

        override suspend fun clearUnread(deviceId: String) = synchronized(lock) {
            val values = ContentValues().apply { put("unreadCount", 0) }
            writableDatabase.update("peers", values, "deviceId = ?", arrayOf(deviceId))
            refreshPeersLocked()
        }

        override suspend fun deleteAll() = synchronized(lock) {
            writableDatabase.delete("peers", null, null)
            refreshPeersLocked()
        }
    }

    private val messageDaoImpl = object : MessageDao {
        override fun observeMessages(chatId: String): Flow<List<MessageEntity>> =
            messagesVersion.map { queryMessages(chatId) }

        override suspend fun getPendingOutgoing(status: String): List<MessageEntity> = synchronized(lock) {
            val result = mutableListOf<MessageEntity>()
            readableDatabase.rawQuery(
                "SELECT * FROM messages WHERE status = ? AND isOutgoing = 1 ORDER BY timestamp ASC",
                arrayOf(status)
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result += cursor.toMessageEntity()
                }
            }
            result
        }

        override suspend fun insertMessage(message: MessageEntity) = synchronized(lock) {
            val values = ContentValues().apply {
                put("id", message.id)
                put("chatId", message.chatId)
                put("senderId", message.senderId)
                put("senderName", message.senderName)
                put("targetId", message.targetId)
                put("contentType", message.contentType)
                put("textContent", message.textContent)
                put("audioFilePath", message.audioFilePath)
                put("durationMs", message.durationMs)
                put("isEncrypted", if (message.isEncrypted) 1 else 0)
                put("isOutgoing", if (message.isOutgoing) 1 else 0)
                put("status", message.status)
                put("hopCount", message.hopCount)
                put("timestamp", message.timestamp)
            }
            writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            messagesVersion.value = messagesVersion.value + 1L
        }

        override suspend fun updateStatus(messageId: String, status: String) = synchronized(lock) {
            val values = ContentValues().apply { put("status", status) }
            writableDatabase.update("messages", values, "id = ?", arrayOf(messageId))
            messagesVersion.value = messagesVersion.value + 1L
        }

        override suspend fun clearChat(chatId: String) = synchronized(lock) {
            writableDatabase.delete("messages", "chatId = ?", arrayOf(chatId))
            messagesVersion.value = messagesVersion.value + 1L
        }

        override suspend fun deleteAll() = synchronized(lock) {
            writableDatabase.delete("messages", null, null)
            messagesVersion.value = messagesVersion.value + 1L
        }
    }

    private fun refreshPeersLocked() {
        val list = mutableListOf<PeerEntity>()
        readableDatabase.rawQuery(
            "SELECT * FROM peers ORDER BY isConnectedDirect DESC, lastSeenAt DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list += cursor.toPeerEntity()
            }
        }
        peersState.value = list
    }

    private fun queryMessages(chatId: String): List<MessageEntity> = synchronized(lock) {
        val list = mutableListOf<MessageEntity>()
        readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE chatId = ? ORDER BY timestamp ASC",
            arrayOf(chatId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list += cursor.toMessageEntity()
            }
        }
        list
    }

    private fun Cursor.toPeerEntity(): PeerEntity = PeerEntity(
        deviceId = getString(getColumnIndexOrThrow("deviceId")),
        nickname = getString(getColumnIndexOrThrow("nickname")),
        publicKeyBase64 = getString(getColumnIndexOrThrow("publicKeyBase64")),
        isConnectedDirect = getInt(getColumnIndexOrThrow("isConnectedDirect")) == 1,
        hopDistance = getInt(getColumnIndexOrThrow("hopDistance")),
        lastSeenAt = getLong(getColumnIndexOrThrow("lastSeenAt")),
        unreadCount = getInt(getColumnIndexOrThrow("unreadCount"))
    )

    private fun Cursor.toMessageEntity(): MessageEntity = MessageEntity(
        id = getString(getColumnIndexOrThrow("id")),
        chatId = getString(getColumnIndexOrThrow("chatId")),
        senderId = getString(getColumnIndexOrThrow("senderId")),
        senderName = getString(getColumnIndexOrThrow("senderName")),
        targetId = getString(getColumnIndexOrThrow("targetId")),
        contentType = getString(getColumnIndexOrThrow("contentType")),
        textContent = getString(getColumnIndexOrThrow("textContent")),
        audioFilePath = getColumnIndexOrThrow("audioFilePath").let { idx ->
            if (isNull(idx)) null else getString(idx)
        },
        durationMs = getLong(getColumnIndexOrThrow("durationMs")),
        isEncrypted = getInt(getColumnIndexOrThrow("isEncrypted")) == 1,
        isOutgoing = getInt(getColumnIndexOrThrow("isOutgoing")) == 1,
        status = getString(getColumnIndexOrThrow("status")),
        hopCount = getInt(getColumnIndexOrThrow("hopCount")),
        timestamp = getLong(getColumnIndexOrThrow("timestamp"))
    )

    companion object {
        private const val DB_NAME = "qareeb_mesh.db"
        private const val DB_VERSION = 1

        fun build(context: Context): QareebDatabase = QareebDatabase(context)
    }
}
