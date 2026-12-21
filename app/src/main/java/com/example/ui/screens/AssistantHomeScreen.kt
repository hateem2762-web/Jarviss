package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.JarvisVisualState
import com.example.model.MainUiState
import com.example.ui.components.ParticleNebulaOrb
import com.example.ui.theme.JarvisBg
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisError
import com.example.ui.theme.JarvisPrimary
import com.example.ui.theme.JarvisSurface

@Composable
fun AssistantHomeScreen(
    uiState: MainUiState,
    onOpenLiveScreen: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    onMicClick: () -> Unit,
    onSendTextCommand: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal single-line top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = JarvisSurface
            ) {
                Text(
                    text = "JARVIS · ${uiState.preferences.executionMode.shortTr.uppercase()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = JarvisPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Row {
                IconButton(
                    onClick = onOpenNotes,
                    modifier = Modifier.testTag("home_notes_button")
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = "Notlar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Ayarlar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Breathing centerpiece Particle Nebula
        Box(
            modifier = Modifier
                .size(230.dp)
                .clip(CircleShape)
                .clickable { onMicClick() }
                .testTag("home_orb_mic_button"),
            contentAlignment = Alignment.Center
        ) {
            ParticleNebulaOrb(
                visualState = uiState.visualState,
                mood = uiState.mood,
                rmsLevel = uiState.rmsLevel
            )
        }

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = onOpenLiveScreen,
            colors = ButtonDefaults.buttonColors(containerColor = JarvisPrimary.copy(alpha = 0.18f)),
            modifier = Modifier
                .border(1.dp, JarvisCyan.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                .testTag("home_open_live_screen_button"),
            shape = RoundedCornerShape(999.dp)
        ) {
            Icon(Icons.Rounded.ScreenShare, contentDescription = null, tint = JarvisCyan)
            Spacer(Modifier.width(8.dp))
            Text("Canlı Ekran Modu", color = JarvisCyan)
        }

        Spacer(Modifier.weight(1f))

        // Frameless live subtitle directly on obsidian surface
        Text(
            text = uiState.errorMessage ?: uiState.lastSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (uiState.errorMessage != null) JarvisError else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        )

        // Minimal input row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        "Bir komut yaz…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendTextCommand(trimmed)
                            inputText = ""
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = JarvisCyan,
                    focusedBorderColor = JarvisPrimary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                    focusedContainerColor = JarvisSurface,
                    unfocusedContainerColor = JarvisSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_command_input")
            )

            IconButton(
                onClick = {
                    val trimmed = inputText.trim()
                    if (trimmed.isNotEmpty()) {
                        onSendTextCommand(trimmed)
                        inputText = ""
                    } else {
                        onMicClick()
                    }
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (uiState.visualState == JarvisVisualState.LISTENING) JarvisCyan else JarvisPrimary
                    )
                    .testTag("home_send_or_mic_button")
            ) {
                Icon(
                    imageVector = if (inputText.isNotBlank()) Icons.Rounded.Send else Icons.Rounded.Mic,
                    contentDescription = if (inputText.isNotBlank()) "Gönder" else "Konuş",
                    tint = JarvisBg
                )
            }
        }
    }
}
