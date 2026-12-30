package com.qareeb.mesh.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.qareeb.mesh.crypto.LocalIdentity
import com.qareeb.mesh.ui.theme.AlertRed
import com.qareeb.mesh.ui.theme.ObsidianBg
import com.qareeb.mesh.ui.theme.RadarEmerald
import com.qareeb.mesh.ui.theme.SlateElevated
import com.qareeb.mesh.ui.theme.SlateSurface
import com.qareeb.mesh.ui.theme.TextPrimary
import com.qareeb.mesh.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsDialog(
    identity: LocalIdentity,
    onSaveNickname: (String) -> Unit,
    onUpdateMaxHops: (Int) -> Unit,
    onUpdateAutoPlay: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    var nickname by remember(identity.nickname) { mutableStateOf(identity.nickname) }
    var hopsSlider by remember(identity.maxHops) { mutableFloatStateOf(identity.maxHops.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = {
            Text(
                text = "إعدادات الهوية والشبكة",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { if (it.length <= 28) nickname = it },
                    label = { Text("الاسم المستعار") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Text(
                        text = "معرّف الجهاز: ${identity.deviceId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "بصمة التشفير (E2EE): ${identity.fingerprint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = RadarEmerald
                    )
                }

                HorizontalDivider(color = SlateElevated)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تشغيل اللاسلكي تلقائياً",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "تشغيل الرسالة الصوتية فور وصولها",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = identity.autoPlayWalkieTalkie,
                        onCheckedChange = onUpdateAutoPlay,
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = RadarEmerald)
                    )
                }

                Column {
                    Text(
                        text = "أقصى عدد قفزات Mesh: ${hopsSlider.roundToInt()}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = hopsSlider,
                        onValueChange = { hopsSlider = it },
                        onValueChangeFinished = { onUpdateMaxHops(hopsSlider.roundToInt()) },
                        valueRange = 1f..5f,
                        steps = 3,
                        colors = SliderDefaults.colors(
                            thumbColor = RadarEmerald,
                            activeTrackColor = RadarEmerald
                        )
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                OutlinedButton(
                    onClick = {
                        onClearHistory()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("مسح سجل المحادثات", color = AlertRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nickname.isNotBlank() && nickname.trim() != identity.nickname) {
                        onSaveNickname(nickname.trim())
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = RadarEmerald)
            ) {
                Text("حفظ", color = ObsidianBg, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = TextSecondary)
            }
        }
    )
}
