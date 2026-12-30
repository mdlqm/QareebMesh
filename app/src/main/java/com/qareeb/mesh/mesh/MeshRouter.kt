package com.qareeb.mesh.mesh

data class RouteDecision(
    val isDuplicate: Boolean,
    val deliverLocally: Boolean,
    val relayPacket: MeshPacket?,
    val excludeEndpointId: String,
    val shouldSendAck: Boolean
)

/**
 * Pure Kotlin Mesh routing core:
 * - Bounded LRU deduplication to prevent broadcast storms and infinite loops.
 * - Multi-hop TTL forwarding (decrements TTL and increments hopCount).
 * - Endpoint-to-DeviceId registry for direct peer tracking.
 */
class MeshRouter(
    private val maxSeenPacketIds: Int = 2_000
) {
    private val lock = Any()
    private val seenIds = LinkedHashSet<String>()
    private val endpointToDeviceId = LinkedHashMap<String, String>()
    private val deviceIdToEndpoint = LinkedHashMap<String, String>()

    fun markOutboundPacketSeen(packetId: String) {
        synchronized(lock) {
            recordSeenLocked(packetId)
        }
    }

    fun registerDirectEndpoint(endpointId: String, deviceId: String) {
        synchronized(lock) {
            endpointToDeviceId[endpointId] = deviceId
            deviceIdToEndpoint[deviceId] = endpointId
        }
    }

    fun unregisterEndpoint(endpointId: String): String? {
        synchronized(lock) {
            val deviceId = endpointToDeviceId.remove(endpointId)
            if (deviceId != null && deviceIdToEndpoint[deviceId] == endpointId) {
                deviceIdToEndpoint.remove(deviceId)
            }
            return deviceId
        }
    }

    fun getDirectEndpointForDevice(deviceId: String): String? =
        synchronized(lock) { deviceIdToEndpoint[deviceId] }

    fun getConnectedEndpoints(): Set<String> =
        synchronized(lock) { endpointToDeviceId.keys.toSet() }

    fun routeIncoming(
        packet: MeshPacket,
        fromEndpointId: String,
        localDeviceId: String
    ): RouteDecision {
        synchronized(lock) {
            if (seenIds.contains(packet.id)) {
                return RouteDecision(
                    isDuplicate = true,
                    deliverLocally = false,
                    relayPacket = null,
                    excludeEndpointId = fromEndpointId,
                    shouldSendAck = false
                )
            }
            recordSeenLocked(packet.id)

            // Ignore packets originated by ourselves that echoed back over the mesh.
            if (packet.senderId == localDeviceId) {
                return RouteDecision(
                    isDuplicate = true,
                    deliverLocally = false,
                    relayPacket = null,
                    excludeEndpointId = fromEndpointId,
                    shouldSendAck = false
                )
            }

            if (packet.hopCount == 0) {
                endpointToDeviceId[fromEndpointId] = packet.senderId
                deviceIdToEndpoint[packet.senderId] = fromEndpointId
            }

            val isBroadcast = packet.targetId == MeshConstants.PUBLIC_ROOM_ID
            val isForMe = isBroadcast ||
                packet.targetId == localDeviceId ||
                packet.type == PacketType.HELLO

            // If packet is a private DM/ACK addressed exclusively to us, we stop relaying it.
            val reachedPrivateDestination =
                !isBroadcast && packet.type != PacketType.HELLO && packet.targetId == localDeviceId

            val relayPacket = if (!reachedPrivateDestination && packet.ttl > 1) {
                packet.copy(
                    ttl = packet.ttl - 1,
                    hopCount = packet.hopCount + 1
                )
            } else {
                null
            }

            val shouldSendAck = packet.targetId == localDeviceId &&
                (packet.type == PacketType.TEXT || packet.type == PacketType.VOICE)

            return RouteDecision(
                isDuplicate = false,
                deliverLocally = isForMe,
                relayPacket = relayPacket,
                excludeEndpointId = fromEndpointId,
                shouldSendAck = shouldSendAck
            )
        }
    }

    private fun recordSeenLocked(packetId: String) {
        if (seenIds.size >= maxSeenPacketIds) {
            val iterator = seenIds.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        seenIds.add(packetId)
    }
}
