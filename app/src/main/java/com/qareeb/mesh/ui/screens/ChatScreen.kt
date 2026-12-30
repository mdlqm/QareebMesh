package com.qareeb.mesh.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.qareeb.mesh.audio.AudioEngineState
import com.qareeb.mesh.data.DeliveryStatus
import com.qareeb.mesh.data.MessageContentType
import com.qareeb.mesh.data.MessageEntity
import com.qareeb.mesh.data.PeerEntity
import com.qareeb.mesh.mesh.MeshConstants
import com.qareeb.mesh.ui.theme.AlertRed
import com.qareeb.mesh.ui.theme.ObsidianBg
import com.qareeb.mesh.ui.theme.RadarEmerald
import com.qareeb.mesh.ui.theme.RadarEmeraldDim
import com.qareeb.mesh.ui.theme.RadioAmber
import com.qareeb.mesh.ui.theme.SlateElevated
import com.qareeb.mesh.ui.theme.SlateSurface
import com.qareeb.mesh.ui.theme.TextPrimary
import com.qareeb.mesh.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chatId: String,
    peer: PeerEntity?,
    messages: List<MessageEntity>,
    audioState: AudioEngineState,
    autoPlayWalkieTalkie: Boolean,
    hasAudioPermission: Boolean,
    onRequestAudioPermission: () -> Unit,
    onToggleAutoPlay: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onStartPtt: () -> Unit,
    onFinishPtt: () -> Unit,
    onCancelPtt: () -> Unit,
    onPlayVoice: (MessageEntity) -> Unit
) {
    val isPublic = chatId == MeshConstants.PUBLIC_ROOM_ID
    val title = if (isPublic) "الغرفة العامة" else (peer?.nickname ?: "محادثة خاصة")
    val subtitle = when {
        isPublic -> "بث عام للجميع ضمن النطاق"
        peer?.isConnectedDirect == true -> "مشفر طرف لطرف E2EE • متصل مباشر"
        peer != null && peer.hopDistance > 0 -> "مشفر E2EE • عبر ${peer.hopDistance} قفزة Mesh"
        else -> "مشفر E2EE • سيصل تلقائياً عند القرب"
    }

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SlateSurface,
                    titleContentColor = TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = TextPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (!isPublic) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = RadarEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPublic) TextSecondary else RadarEmerald
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleAutoPlay(!autoPlayWalkieTalkie) }) {
                        Icon(
                            imageVector = if (autoPlayWalkieTalkie) {
                                Icons.Rounded.VolumeUp
                            } else {
                                Icons.Rounded.VolumeOff
                            },
                            contentDescription = "التشغيل التلقائي للاسلكي",
                            tint = if (autoPlayWalkieTalkie) RadioAmber else TextSecondary
                        )
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SlateSurface)
            ) {
                if (audioState.isRecording) {
                    RecordingBanner(
                        durationMs = audioState.recordingDurationMs,
                        level = audioState.recordingLevel
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("اكتب رسالة أو اضغط مطولاً للاسلكي...") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RadarEmerald,
                            unfocusedBorderColor = SlateElevated,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedPlaceholderColor = TextSecondary,
                            unfocusedPlaceholderColor = TextSecondary
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    if (inputText.isNotBlank()) {
                        Surface(
                            onClick = {
                                onSendText(inputText)
                                inputText = ""
                            },
                            shape = CircleShape,
                            color = RadarEmerald,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "إرسال",
                                    tint = ObsidianBg
                                )
                            }
                        }
                    } else {
                        // Push-to-Talk Walkie-Talkie Hold Button
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(if (audioState.isRecording) AlertRed else RadioAmber)
                                .pointerInput(hasAudioPermission) {
                                    detectTapGestures(
                                        onPress = {
                                            if (!hasAudioPermission) {
                                                onRequestAudioPermission()
                                                return@detectTapGestures
                                            }
                                            onStartPtt()
                                            val released = tryAwaitRelease()
                                            if (released) {
                                                onFinishPtt()
                                            } else {
                                                onCancelPtt()
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "اضغط مطولاً للتحدث (لاسلكي)",
                                tint = ObsidianBg,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isPublic) "الغرفة العامة جاهزة" else "ابدأ المحادثة المشفرة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "اكتب رسالة نصية أو اضغط مطولاً على الزر البرتقالي للتحدث كجهاز لاسلكي.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        showSenderName = isPublic && !msg.isOutgoing,
                        isPlaying = audioState.playingMessageId == msg.id,
                        onPlayVoice = { onPlayVoice(msg) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingBanner(durationMs: Long, level: Float) {
    val seconds = (durationMs / 1000).toInt()
    val formatted = "%d:%02d".format(seconds / 60, seconds % 60)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AlertRed.copy(alpha = 0.16f))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🎙️ بث لاسلكي مباشر... ارفع إصبعك للإرسال",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = AlertRed
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { level.coerceIn(0.08f, 1f) },
            color = AlertRed,
            trackColor = SlateElevated,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun MessageBubble(
    message: MessageEntity,
    showSenderName: Boolean,
    isPlaying: Boolean,
    onPlayVoice: () -> Unit
) {
    val alignment = if (message.isOutgoing) Alignment.End else Alignment.Start
    val bubbleColor = if (message.isOutgoing) RadarEmeraldDim else SlateElevated
    val timeText = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isOutgoing) 18.dp else 4.dp,
                bottomEnd = if (message.isOutgoing) 4.dp else 18.dp
            ),
            color = bubbleColor,
            modifier = Modifier.widthIn(min = 96.dp, max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = RadarEmerald
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                }

                if (message.contentType == MessageContentType.VOICE) {
                    val secs = ((message.durationMs + 500) / 1000).coerceAtLeast(1)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onPlayVoice,
                            shape = CircleShape,
                            color = if (isPlaying) AlertRed else RadioAmber,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = "تشغيل الصوت",
                                    tint = ObsidianBg
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "رسالة لاسلكية",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "0:%02d".format(secs),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    Text(
                        text = message.textContent,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    if (message.hopCount > 0) {
                        Text(
                            text = "• Mesh (${message.hopCount})",
                            style = MaterialTheme.typography.labelSmall,
                            color = RadioAmber
                        )
                    }
                    if (message.isOutgoing) {
                        val tick = when (message.status) {
                            DeliveryStatus.DELIVERED -> "✓✓"
                            DeliveryStatus.SENT -> "✓"
                            DeliveryStatus.PENDING -> "⏳"
                            else -> "!"
                        }
                        Text(
                            text = tick,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.status == DeliveryStatus.DELIVERED) RadarEmerald else TextSecondary
                        )
                    }
                }
            }
        }
    }
}
