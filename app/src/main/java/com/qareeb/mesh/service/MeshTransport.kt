package com.qareeb.mesh.service

import java.io.File

enum class MeshStatus {
    IDLE,
    STARTING,
    ACTIVE,
    ERROR
}

data class MeshRuntimeState(
    val status: MeshStatus = MeshStatus.IDLE,
    val directConnectedCount: Int = 0,
    val discoveredEndpointsCount: Int = 0,
    val errorMessage: String? = null
)

interface MeshTransport {
    fun sendBytesToAll(bytes: ByteArray, excludeEndpointId: String? = null): Boolean
    fun sendBytesToEndpoint(endpointId: String, bytes: ByteArray): Boolean
    fun sendFileToAll(file: File, excludeEndpointId: String? = null): Boolean
    fun sendFileToEndpoint(endpointId: String, file: File): Boolean
}
