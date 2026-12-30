package com.qareeb.mesh.mesh

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

object MeshConstants {
    const val SERVICE_ID = "com.qareeb.mesh.NEARBY_V1"
    const val PUBLIC_ROOM_ID = "ALL"
    const val DEFAULT_TTL = 3
    const val MAX_TTL = 5
    const val HELLO_TTL = 2
}

@Serializable
enum class PacketType {
    HELLO,
    TEXT,
    VOICE,
    ACK
}

@Serializable
data class MeshPacket(
    val id: String = UUID.randomUUID().toString(),
    val type: PacketType,
    val senderId: String,
    val senderName: String,
    val senderPublicKey: String,
    val targetId: String,
    val payload: String = "",
    val encrypted: Boolean = false,
    val ttl: Int = MeshConstants.DEFAULT_TTL,
    val hopCount: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val ackMessageId: String? = null,
    val durationMs: Long = 0L
)

object MeshJson {
    val codec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodePacket(packet: MeshPacket): ByteArray =
        codec.encodeToString(packet).toByteArray(Charsets.UTF_8)

    fun decodePacket(bytes: ByteArray): MeshPacket =
        codec.decodeFromString(bytes.toString(Charsets.UTF_8))
}

data class VoiceFrame(
    val header: MeshPacket,
    val audioBytes: ByteArray
)

/**
 * Packages a VOICE MeshPacket header + (optionally E2EE encrypted) audio bytes into a single
 * self-contained binary frame suitable for Nearby FILE payloads and multi-hop Mesh relay.
 *
 * Format: [4B magic "QRBV"][4B big-endian headerLen][headerJsonBytes][audioBytes]
 */
object VoiceFrameCodec {
    private val MAGIC = byteArrayOf('Q'.code.toByte(), 'R'.code.toByte(), 'B'.code.toByte(), 'V'.code.toByte())
    private const val MAX_HEADER_BYTES = 64 * 1024

    fun encode(header: MeshPacket, audioBytes: ByteArray): ByteArray {
        val headerBytes = MeshJson.encodePacket(header)
        require(headerBytes.size <= MAX_HEADER_BYTES) { "Voice frame header exceeds max size" }
        val baos = ByteArrayOutputStream(8 + headerBytes.size + audioBytes.size)
        DataOutputStream(baos).use { out ->
            out.write(MAGIC)
            out.writeInt(headerBytes.size)
            out.write(headerBytes)
            out.write(audioBytes)
        }
        return baos.toByteArray()
    }

    fun decode(frameBytes: ByteArray): VoiceFrame {
        require(frameBytes.size >= 8) { "Voice frame too short" }
        DataInputStream(ByteArrayInputStream(frameBytes)).use { input ->
            val magic = ByteArray(4)
            input.readFully(magic)
            require(magic.contentEquals(MAGIC)) { "Invalid voice frame magic" }
            val headerLen = input.readInt()
            require(headerLen in 1..MAX_HEADER_BYTES) { "Invalid voice frame header length: $headerLen" }
            require(8 + headerLen <= frameBytes.size) { "Truncated voice frame" }
            val headerBytes = ByteArray(headerLen)
            input.readFully(headerBytes)
            val audioLen = frameBytes.size - 8 - headerLen
            val audioBytes = ByteArray(audioLen)
            if (audioLen > 0) {
                input.readFully(audioBytes)
            }
            return VoiceFrame(
                header = MeshJson.decodePacket(headerBytes),
                audioBytes = audioBytes
            )
        }
    }
}
