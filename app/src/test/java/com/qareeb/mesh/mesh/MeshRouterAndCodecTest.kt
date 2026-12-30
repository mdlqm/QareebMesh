package com.qareeb.mesh.mesh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshRouterAndCodecTest {

    @Test
    fun broadcastPacket_deliversLocallyAndRelaysWithDecrementedTtl() {
        val router = MeshRouter()
        val packet = MeshPacket(
            id = "msg-1",
            type = PacketType.TEXT,
            senderId = "DEV_A",
            senderName = "أحمد",
            senderPublicKey = "PUB_A",
            targetId = MeshConstants.PUBLIC_ROOM_ID,
            payload = "يا شباب وينكم؟",
            ttl = 3,
            hopCount = 0
        )

        val decision = router.routeIncoming(packet, fromEndpointId = "ep_1", localDeviceId = "DEV_B")
        assertFalse(decision.isDuplicate)
        assertTrue(decision.deliverLocally)
        assertFalse(decision.shouldSendAck)
        assertNotNull(decision.relayPacket)
        assertEquals(2, decision.relayPacket!!.ttl)
        assertEquals(1, decision.relayPacket!!.hopCount)
        assertEquals("ep_1", decision.excludeEndpointId)

        // Duplicate packet arriving via another hop must be dropped
        val dup = router.routeIncoming(packet, fromEndpointId = "ep_2", localDeviceId = "DEV_B")
        assertTrue(dup.isDuplicate)
        assertFalse(dup.deliverLocally)
        assertNull(dup.relayPacket)
    }

    @Test
    fun privatePacketForAnotherPeer_relaysWithoutLocalDelivery() {
        val router = MeshRouter()
        val dm = MeshPacket(
            id = "dm-1",
            type = PacketType.TEXT,
            senderId = "DEV_A",
            senderName = "أحمد",
            senderPublicKey = "PUB_A",
            targetId = "DEV_C",
            payload = "CIPHERTEXT",
            encrypted = true,
            ttl = 3,
            hopCount = 0
        )

        val middleDecision = router.routeIncoming(dm, fromEndpointId = "ep_a", localDeviceId = "DEV_B")
        assertFalse(middleDecision.deliverLocally)
        assertFalse(middleDecision.shouldSendAck)
        assertNotNull(middleDecision.relayPacket)
        assertEquals(2, middleDecision.relayPacket!!.ttl)
        assertEquals(1, middleDecision.relayPacket!!.hopCount)

        // Now DEV_C receives the relayed packet
        val destRouter = MeshRouter()
        val destDecision = destRouter.routeIncoming(
            middleDecision.relayPacket!!,
            fromEndpointId = "ep_b",
            localDeviceId = "DEV_C"
        )
        assertTrue(destDecision.deliverLocally)
        assertTrue(destDecision.shouldSendAck)
        // Reached private destination -> stop relaying
        assertNull(destDecision.relayPacket)
    }

    @Test
    fun voiceFrameCodec_preservesHeaderAndBinaryAudio() {
        val header = MeshPacket(
            id = "voice-42",
            type = PacketType.VOICE,
            senderId = "DEV_A",
            senderName = "سالم",
            senderPublicKey = "PUB_A",
            targetId = "DEV_B",
            encrypted = true,
            ttl = 3,
            durationMs = 4_250L
        )
        val audio = byteArrayOf(0, 1, 2, 127, -128, 55, 99)

        val encoded = VoiceFrameCodec.encode(header, audio)
        val decoded = VoiceFrameCodec.decode(encoded)

        assertEquals(header.id, decoded.header.id)
        assertEquals(header.durationMs, decoded.header.durationMs)
        assertEquals(PacketType.VOICE, decoded.header.type)
        assertArrayEquals(audio, decoded.audioBytes)
    }
}
