package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ExecutionMode
import com.example.model.JarvisPreferences
import com.example.ui.theme.JarvisBg
import com.example.ui.theme.JarvisError
import com.example.ui.theme.JarvisPrimary
import com.example.ui.theme.JarvisSecondary
import com.example.ui.theme.JarvisSurface
import com.example.ui.theme.JarvisTertiary

@Composable
fun SettingsScreen(
    preferences: JarvisPreferences,
    hasAccessibility: Boolean,
    hasOverlay: Boolean,
    hasMic: Boolean,
    onSelectExecutionMode: (ExecutionMode) -> Unit,
    onToggleSpeakReplies: (Boolean) -> Unit,
    onToggleAutoExecute: (Boolean) -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSelectCommentaryInterval: (Int) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onExitApp: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Geri")
            }
            Text("Ayarlar", style = MaterialTheme.typography.headlineSmall)
        }

        Text("Yürütme Modu", style = MaterialTheme.typography.titleMedium, color = JarvisPrimary)
        ExecutionMode.entries.forEach { mode ->
            val selected = preferences.executionMode == mode
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) JarvisPrimary.copy(alpha = 0.14f) else JarvisSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        1.dp,
                        if (selected) JarvisPrimary else Color.White.copy(alpha = 0.08f),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable { onSelectExecutionMode(mode) }
                    .testTag("settings_mode_${mode.name.lowercase()}")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(mode.labelTr, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        mode.descriptionTr,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Sistem İzinleri", style = MaterialTheme.typography.titleMedium, color = JarvisPrimary)
        PermissionRow(
            title = "Erişilebilirlik (Gerçek Dokunma & Çizim)",
            granted = hasAccessibility,
            onClick = onOpenAccessibilitySettings,
            tag = "perm_accessibility_button"
        )
        PermissionRow(
            title = "Üstte Göster (Görünür İmleç & Kayan Pencere)",
            granted = hasOverlay,
            onClick = onOpenOverlaySettings,
            tag = "perm_overlay_button"
        )
        PermissionRow(
            title = "Mikrofon İzni",
            granted = hasMic,
            onClick = onRequestMicPermission,
            tag = "perm_mic_button"
        )

        Spacer(Modifier.height(4.dp))
        Text("Yüzen Baloncuk ve Uyandırma", style = MaterialTheme.typography.titleMedium, color = JarvisPrimary)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = JarvisSurface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Yüzen Baloncuk")
                        Text(
                            "Uygulamadan geri çıkınca hızlı kontrol baloncuğunu göster.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.floatingBubbleEnabled,
                        onCheckedChange = onToggleFloatingBubble,
                        modifier = Modifier.testTag("settings_floating_bubble_switch")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("\"Jarvis\" Uyandırma Kelimesi")
                        Text(
                            if (hasMic) {
                                "Telefonu kullanırken \"Jarvis\" dediğinde otomatik açılsın."
                            } else {
                                "Açmak için önce mikrofon izni gereklidir."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.wakeWordEnabled && hasMic,
                        onCheckedChange = onToggleWakeWord,
                        modifier = Modifier.testTag("settings_wake_word_switch")
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Ses ve Sürekli Yorum", style = MaterialTheme.typography.titleMedium, color = JarvisPrimary)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = JarvisSurface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Yanıtları Sesli Oku")
                    Switch(checked = preferences.speakReplies, onCheckedChange = onToggleSpeakReplies)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Eylemleri Otomatik Yürüt")
                    Switch(checked = preferences.autoExecuteActions, onCheckedChange = onToggleAutoExecute)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Yorum Sıklığı")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 6, 10).forEach { sec ->
                            val selected = preferences.commentaryIntervalSec == sec
                            Button(
                                onClick = { onSelectCommentaryInterval(sec) },
                                enabled = !selected,
                                modifier = Modifier.testTag("interval_${sec}s_button")
                            ) {
                                Text("${sec}sn")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onExitApp,
            colors = ButtonDefaults.buttonColors(
                containerColor = JarvisError.copy(alpha = 0.2f),
                contentColor = JarvisError
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisError.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .testTag("settings_exit_app_button")
        ) {
            Text("JARVIS'i Tamamen Kapat")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = JarvisSurface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = if (granted) "Etkin" else "İzin gerekli",
                tint = if (granted) JarvisTertiary else JarvisSecondary
            )
        }
    }
}
