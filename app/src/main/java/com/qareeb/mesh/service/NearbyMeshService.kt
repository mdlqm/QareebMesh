package com.qareeb.mesh.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.qareeb.mesh.MainActivity
import com.qareeb.mesh.QareebApp
import com.qareeb.mesh.R
import com.qareeb.mesh.data.MeshRepository
import com.qareeb.mesh.mesh.MeshConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground Service managing Google Nearby Connections (Bluetooth + Wi-Fi Direct auto-upgrade)
 * using Strategy.P2P_CLUSTER so nearby phones form an automatic local offline mesh.
 */
class NearbyMeshService : Service(), MeshTransport {

    private lateinit var connectionsClient: ConnectionsClient
    private lateinit var repository: MeshRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val connectedEndpoints = ConcurrentHashMap.newKeySet<String>()
    private val discoveredEndpoints = ConcurrentHashMap<String, String>()
    private val pendingConnectionRequests = ConcurrentHashMap.newKeySet<String>()
    private val incomingFilePayloads = ConcurrentHashMap<Long, Payload>()
    private val incomingFileOrigins = ConcurrentHashMap<Long, String>()

    private var isAdvertising = false
    private var isDiscovering = false

    override fun onCreate() {
        super.onCreate()
        connectionsClient = Nearby.getConnectionsClient(this)
        repository = (application as QareebApp).meshRepository
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMesh()
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                startInForeground()
                startMesh()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopMesh()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground() {
        val notification = buildNotification(connectedCount = connectedEndpoints.size)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMesh() {
        if (isAdvertising && isDiscovering) return
        repository.attachTransport(this)
        repository.updateRuntimeState(
            MeshRuntimeState(
                status = MeshStatus.STARTING,
                directConnectedCount = connectedEndpoints.size,
                discoveredEndpointsCount = discoveredEndpoints.size
            )
        )

        val identity = repository.identity.value
        val endpointTag = "${identity.deviceId}|${identity.nickname}"

        val advertisingOptions = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        connectionsClient.startAdvertising(
            endpointTag,
            MeshConstants.SERVICE_ID,
            connectionLifecycleCallback,
            advertisingOptions
        ).addOnSuccessListener {
            isAdvertising = true
            publishActiveState()
        }.addOnFailureListener { err ->
            isAdvertising = false
            publishErrorState("تعذر بدء البث المحلي: ${err.localizedMessage ?: "تحقق من البلوتوث والواي فاي"}")
        }

        val discoveryOptions = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        connectionsClient.startDiscovery(
            MeshConstants.SERVICE_ID,
            endpointDiscoveryCallback,
            discoveryOptions
        ).addOnSuccessListener {
            isDiscovering = true
            publishActiveState()
        }.addOnFailureListener { err ->
            isDiscovering = false
            publishErrorState("تعذر بدء البحث المحلي: ${err.localizedMessage ?: "تحقق من الأذونات"}")
        }
    }

    private fun stopMesh() {
        runCatching { connectionsClient.stopAdvertising() }
        runCatching { connectionsClient.stopDiscovery() }
        runCatching { connectionsClient.stopAllEndpoints() }
        isAdvertising = false
        isDiscovering = false
        connectedEndpoints.clear()
        discoveredEndpoints.clear()
        pendingConnectionRequests.clear()
        incomingFilePayloads.clear()
        incomingFileOrigins.clear()
        repository.attachTransport(null)
        repository.updateRuntimeState(MeshRuntimeState(status = MeshStatus.IDLE))
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            discoveredEndpoints[endpointId] = info.endpointName
            publishActiveState()

            if (connectedEndpoints.contains(endpointId) || pendingConnectionRequests.contains(endpointId)) {
                return
            }

            val localId = repository.identity.value.deviceId
            val remoteId = info.endpointName.substringBefore("|", missingDelimiterValue = endpointId)

            // Deterministic tie-breaker reduces simultaneous connect collisions; fallback triggers if needed.
            if (localId >= remoteId) {
                requestConnectionSafe(endpointId)
            } else {
                serviceScope.launch {
                    delay(1_800L)
                    if (discoveredEndpoints.containsKey(endpointId) &&
                        !connectedEndpoints.contains(endpointId) &&
                        !pendingConnectionRequests.contains(endpointId)
                    ) {
                        requestConnectionSafe(endpointId)
                    }
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            discoveredEndpoints.remove(endpointId)
            pendingConnectionRequests.remove(endpointId)
            publishActiveState()
        }
    }

    private fun requestConnectionSafe(endpointId: String) {
        if (!pendingConnectionRequests.add(endpointId)) return
        val identity = repository.identity.value
        val endpointTag = "${identity.deviceId}|${identity.nickname}"
        connectionsClient.requestConnection(
            endpointTag,
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener {
            pendingConnectionRequests.remove(endpointId)
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingConnectionRequests.remove(endpointId)
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                connectedEndpoints.add(endpointId)
                publishActiveState()
                updateNotification()
                repository.onEndpointConnected(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            connectedEndpoints.remove(endpointId)
            pendingConnectionRequests.remove(endpointId)
            publishActiveState()
            updateNotification()
            repository.onEndpointDisconnected(endpointId)
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val bytes = payload.asBytes() ?: return
                    repository.onIncomingBytesPacket(bytes, endpointId)
                }

                Payload.Type.FILE -> {
                    incomingFilePayloads[payload.id] = payload
                    incomingFileOrigins[payload.id] = endpointId
                }

                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                val payload = incomingFilePayloads.remove(update.payloadId) ?: return
                val origin = incomingFileOrigins.remove(update.payloadId) ?: endpointId
                readCompletedFilePayload(payload, origin)
            } else if (update.status == PayloadTransferUpdate.Status.FAILURE ||
                update.status == PayloadTransferUpdate.Status.CANCELED
            ) {
                incomingFilePayloads.remove(update.payloadId)
                incomingFileOrigins.remove(update.payloadId)
            }
        }
    }

    private fun readCompletedFilePayload(payload: Payload, fromEndpointId: String) {
        val nearbyFile = payload.asFile() ?: return
        serviceScope.launch(Dispatchers.IO) {
            val bytes = runCatching {
                val uri = nearbyFile.asUri()
                if (uri != null) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } else {
                    nearbyFile.asParcelFileDescriptor()?.use { pfd ->
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
                    }
                }
            }.getOrNull()

            if (bytes != null && bytes.isNotEmpty()) {
                repository.onIncomingVoiceFrameBytes(bytes, fromEndpointId)
            }
        }
    }

    override fun sendBytesToAll(bytes: ByteArray, excludeEndpointId: String?): Boolean {
        val targets = connectedEndpoints.filter { it != excludeEndpointId }
        if (targets.isEmpty()) return false
        connectionsClient.sendPayload(targets, Payload.fromBytes(bytes))
        return true
    }

    override fun sendBytesToEndpoint(endpointId: String, bytes: ByteArray): Boolean {
        if (!connectedEndpoints.contains(endpointId)) return false
        connectionsClient.sendPayload(endpointId, Payload.fromBytes(bytes))
        return true
    }

    override fun sendFileToAll(file: File, excludeEndpointId: String?): Boolean {
        val targets = connectedEndpoints.filter { it != excludeEndpointId }
        if (targets.isEmpty() || !file.exists()) return false
        val payload = runCatching { Payload.fromFile(file) }.getOrNull() ?: return false
        connectionsClient.sendPayload(targets, payload)
        return true
    }

    override fun sendFileToEndpoint(endpointId: String, file: File): Boolean {
        if (!connectedEndpoints.contains(endpointId) || !file.exists()) return false
        val payload = runCatching { Payload.fromFile(file) }.getOrNull() ?: return false
        connectionsClient.sendPayload(endpointId, payload)
        return true
    }

    private fun publishActiveState() {
        val status = if (isAdvertising || isDiscovering) MeshStatus.ACTIVE else MeshStatus.STARTING
        repository.updateRuntimeState(
            MeshRuntimeState(
                status = status,
                directConnectedCount = connectedEndpoints.size,
                discoveredEndpointsCount = discoveredEndpoints.size,
                errorMessage = null
            )
        )
    }

    private fun publishErrorState(message: String) {
        repository.updateRuntimeState(
            MeshRuntimeState(
                status = if (isAdvertising || isDiscovering) MeshStatus.ACTIVE else MeshStatus.ERROR,
                directConnectedCount = connectedEndpoints.size,
                discoveredEndpointsCount = discoveredEndpoints.size,
                errorMessage = message
            )
        )
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.mesh_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.mesh_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(connectedCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (connectedCount == 0) {
            "جارٍ البحث عن أجهزة قريبة عبر البلوتوث وWi-Fi Direct..."
        } else {
            "متصل بـ $connectedCount جهاز قريب بدون إنترنت"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.mesh_notification_title))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(connectedEndpoints.size))
    }

    companion object {
        private const val CHANNEL_ID = "qareeb_mesh_channel"
        private const val NOTIFICATION_ID = 1042
        private const val ACTION_START = "com.qareeb.mesh.action.START"
        private const val ACTION_STOP = "com.qareeb.mesh.action.STOP"

        fun start(context: Context) {
            val intent = Intent(context, NearbyMeshService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, NearbyMeshService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
