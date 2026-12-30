package com.qareeb.mesh.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qareeb.mesh.crypto.LocalIdentity
import com.qareeb.mesh.data.PeerEntity
import com.qareeb.mesh.mesh.MeshConstants
import com.qareeb.mesh.service.MeshRuntimeState
import com.qareeb.mesh.service.MeshStatus
import com.qareeb.mesh.ui.theme.AlertRed
import com.qareeb.mesh.ui.theme.ObsidianBg
import com.qareeb.mesh.ui.theme.RadarEmerald
import com.qareeb.mesh.ui.theme.RadarEmeraldDim
import com.qareeb.mesh.ui.theme.RadioAmber
import com.qareeb.mesh.ui.theme.SkyDirect
import com.qareeb.mesh.ui.theme.SlateElevated
import com.qareeb.mesh.ui.theme.SlateSurface
import com.qareeb.mesh.ui.theme.TextPrimary
import com.qareeb.mesh.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadarScreen(
    identity: LocalIdentity,
    runtimeState: MeshRuntimeState,
    peers: List<PeerEntity>,
    hasCorePermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleMesh: (Boolean) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val isActive = runtimeState.status == MeshStatus.ACTIVE || runtimeState.status == MeshStatus.STARTING

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianBg,
                    titleContentColor = TextPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = "قريب",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${identity.nickname} • #${identity.deviceId.take(6)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "الإعدادات",
                            tint = TextSecondary
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Permission prompt card if missing Bluetooth/Nearby permissions
            if (!hasCorePermissions) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = RadioAmber.copy(alpha = 0.14f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = RadioAmber
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "الأذونات مطلوبة للتواصل بدون نت",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RadioAmber
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "يحتاج قريب لإذن البلوتوث والأجهزة القريبة والميكروفون لاكتشاف الجوالات حولك وإرسال اللاسلكي.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onRequestPermissions,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RadioAmber)
                            ) {
                                Text("منح الأذونات وتشغيل الرادار", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Radar Hero Card
            item {
                RadarHeroCard(
                    runtimeState = runtimeState,
                    isActive = isActive,
                    onToggle = {
                        if (!hasCorePermissions) {
                            onRequestPermissions()
                        } else {
                            onToggleMesh(!isActive)
                        }
                    }
                )
            }

            // Public Broadcast Room Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenChat(MeshConstants.PUBLIC_ROOM_ID) },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SlateSurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(RadarEmeraldDim.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = null,
                                tint = RadarEmerald,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "الغرفة العامة (بث للجميع)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "رسائل نصية ولاسلكي فوري لكل الأجهزة ضمن النطاق",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Nearby Peers Section Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الأجهزة القريبة (${peers.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary
                    )
                    Text(
                        text = "محادثات خاصة مشفرة E2EE",
                        style = MaterialTheme.typography.labelSmall,
                        color = RadarEmerald
                    )
                }
            }

            if (peers.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = SlateSurface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (isActive) {
                                    "جارٍ مسح النطاق المحيط بك..."
                                } else {
                                    "الشبكة المحلية متوقفة"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isActive) {
                                    "افتح تطبيق قريب على جوال آخر قريب منك وسيظهر هنا تلقائياً عبر البلوتوث وWi-Fi Direct."
                                } else {
                                    "اضغط زر التشغيل بالأعلى لبدء اكتشاف الأجهزة القريبة بدون إنترنت."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(peers, key = { it.deviceId }) { peer ->
                    PeerRowCard(
                        peer = peer,
                        onClick = { onOpenChat(peer.deviceId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RadarHeroCard(
    runtimeState: MeshRuntimeState,
    isActive: Boolean,
    onToggle: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "radar_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_progress"
    )

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SlateSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(112.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val maxRadius = size.minDimension / 2f
                    if (isActive) {
                        drawCircle(
                            color = RadarEmerald.copy(alpha = (1f - pulse) * 0.45f),
                            radius = maxRadius * pulse,
                            style = Stroke(width = 4f)
                        )
                        val pulse2 = (pulse + 0.5f) % 1f
                        drawCircle(
                            color = RadarEmerald.copy(alpha = (1f - pulse2) * 0.35f),
                            radius = maxRadius * pulse2,
                            style = Stroke(width = 3f)
                        )
                    } else {
                        drawCircle(
                            color = SlateElevated,
                            radius = maxRadius * 0.78f,
                            style = Stroke(width = 3f)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(if (isActive) RadarEmerald.copy(alpha = 0.18f) else SlateElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = if (isActive) RadarEmerald else TextSecondary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = when (runtimeState.status) {
                    MeshStatus.ACTIVE -> "الرادار المحلي نشط"
                    MeshStatus.STARTING -> "جارٍ تشغيل البلوتوث وWi-Fi Direct..."
                    MeshStatus.ERROR -> "حدث خطأ في الاتصال المحلي"
                    MeshStatus.IDLE -> "الشبكة المحلية متوقفة"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (runtimeState.status == MeshStatus.ERROR) AlertRed else TextPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = runtimeState.errorMessage ?: if (isActive) {
                    "متصل مباشر: ${runtimeState.directConnectedCount} • مكتشف حولك: ${runtimeState.discoveredEndpointsCount}"
                } else {
                    "يعمل بدون إنترنت عبر Bluetooth + Wi-Fi Direct"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onToggle,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isActive) SlateElevated else RadarEmerald,
                    contentColor = if (isActive) TextPrimary else ObsidianBg
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isActive) "إيقاف الشبكة المحلية" else "تشغيل الرادار المحلي",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PeerRowCard(
    peer: PeerEntity,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SlateSurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (peer.isConnectedDirect) SkyDirect.copy(alpha = 0.2f) else SlateElevated),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = peer.nickname.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (peer.isConnectedDirect) SkyDirect else TextSecondary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = peer.nickname,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "مشفر",
                        tint = RadarEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                val statusLabel = when {
                    peer.isConnectedDirect -> "متصل مباشر (Bluetooth / Wi-Fi Direct)"
                    peer.hopDistance > 0 -> "متاح عبر Mesh • ${peer.hopDistance} قفزة"
                    else -> "خارج النطاق حالياً (سيُرسل عند عودته)"
                }
                val statusColor = when {
                    peer.isConnectedDirect -> RadarEmerald
                    peer.hopDistance > 0 -> RadioAmber
                    else -> TextSecondary
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }

            if (peer.unreadCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = RadarEmerald
                ) {
                    Text(
                        text = peer.unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ObsidianBg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
