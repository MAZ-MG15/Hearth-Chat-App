package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.ai.AnimeStickerGenerator
import com.example.ai.AnimeStickerStyle
import com.example.ai.StickerGenState
import com.example.audio.AmbientScene
import com.example.data.DecryptedMessage
import com.example.data.UiState
import com.example.ui.ActiveChatSession
import com.example.ui.components.BreathingWarmthOrb
import com.example.ui.components.HearthAvatar
import com.example.ui.components.SafetyIdenticonGrid
import com.example.ui.components.feelingAccentColor
import com.example.ui.components.formatQuietTime
import com.example.ui.theme.LocalHearthColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatDetailScreen(
    session: ActiveChatSession,
    messagesState: UiState<List<DecryptedMessage>>,
    ambientPlaying: Boolean,
    activeScene: AmbientScene,
    stickerGenState: StickerGenState,
    onBack: () -> Unit,
    onSendMessage: (String) -> Unit,
    onSendWarmth: () -> Unit,
    onShareAmbient: (AmbientScene) -> Unit,
    onApplyScene: (AmbientScene) -> Unit,
    onGenerateAnimeSticker: (Bitmap, AnimeStickerStyle) -> Unit,
    onResetStickerGen: () -> Unit,
    onSendAnimeSticker: (Bitmap, String, onDone: () -> Unit) -> Unit,
    onSendQuickComfort: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val hearth = LocalHearthColors.current
    var draft by remember { mutableStateOf("") }
    var showVerifySheet by remember { mutableStateOf(false) }
    var showAmbientPicker by remember { mutableStateOf(false) }
    var showStickerStudio by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val messageCount = (messagesState as? UiState.Success)?.data?.size ?: 0
    LaunchedEffect(messageCount) {
        if (messageCount > 0) {
            listState.animateScrollToItem(messageCount - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
    ) {
        // Minimalist Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("chat_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Whispers",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                val peerMoodColor = if (session.selfConversation) null else feelingAccentColor(session.peerFeelingMood)
                HearthAvatar(
                    name = session.peerDisplayName,
                    isSelf = session.selfConversation,
                    avatarB64 = session.peerAvatarB64,
                    moodRingColor = peerMoodColor,
                    size = 40.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.peerDisplayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Encrypted",
                            tint = hearth.safeAccent,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (session.selfConversation) "Private E2EE Journal" else "End-to-End Encrypted",
                            style = MaterialTheme.typography.labelSmall,
                            color = hearth.safeAccent
                        )
                    }
                }
                IconButton(
                    onClick = { showVerifySheet = true },
                    modifier = Modifier.testTag("verify_safety_number_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Verify safety number",
                        tint = hearth.safeAccent
                    )
                }
            }
        }

        // Messages List
        Box(modifier = Modifier.weight(1f)) {
            when (messagesState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }

                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = messagesState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is UiState.Success -> {
                    val messages = messagesState.data
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = hearth.safeContainer.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, hearth.safeAccent.copy(alpha = 0.2f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = hearth.safeAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Messages are encrypted with ECDH P-256 & AES-256-GCM before leaving this device.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (messages.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    BreathingWarmthOrb(modifier = Modifier.size(84.dp))
                                    Text(
                                        text = "A calm, blank page.",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Write a quiet thought or send a gentle pulse of warmth.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            items(items = messages, key = { it.id }) { msg ->
                                MessageBubble(
                                    message = msg,
                                    onApplyScene = onApplyScene,
                                    onLongPress = {
                                        if (msg.fromMe) pendingDeleteId = msg.id
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Comfort Action Strip (Ambient Invite & Warmth Pulse)
        if (showAmbientPicker) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AmbientScene.entries) { scene ->
                    FilterChip(
                        selected = ambientPlaying && activeScene == scene,
                        onClick = {
                            onShareAmbient(scene)
                            showAmbientPicker = false
                        },
                        label = { Text("Invite: ${scene.label}") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Waves,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        // Composer Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { showAmbientPicker = !showAmbientPicker },
                    modifier = Modifier.testTag("chat_ambient_invite_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Waves,
                        contentDescription = "Share ambient soundscape",
                        tint = if (showAmbientPicker) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showStickerStudio = true },
                    modifier = Modifier.testTag("chat_sticker_studio_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = "Create live anime sticker",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onSendWarmth,
                    modifier = Modifier.testTag("chat_send_warmth_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Send quiet warmth",
                        tint = hearth.warmthAccent
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 2000) draft = it },
                    placeholder = { Text("Write quietly…") },
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                IconButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendMessage(draft)
                            draft = ""
                        }
                    },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .clip(CircleShape)
                        .background(
                            if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send encrypted message",
                        tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (showVerifySheet) {
        ModalBottomSheet(
            onDismissRequest = { showVerifySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Verify Safety Number",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                SafetyIdenticonGrid(bits = session.identiconBits, size = 104.dp)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, hearth.safeAccent.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = session.safetyNumber,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                Text(
                    text = "If these digits and pattern match on ${session.peerDisplayName}'s screen, your thread is cryptographically verified end-to-end.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Cipher: ECDH P-256 • HKDF-SHA256 • AES-256-GCM",
                    style = MaterialTheme.typography.labelSmall,
                    color = hearth.safeAccent
                )
            }
        }
    }

    pendingDeleteId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Remove encrypted message?") },
            text = { Text("This deletes the ciphertext from the conversation permanently.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMessage(idToDelete)
                        pendingDeleteId = null
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showStickerStudio) {
        AnimeStickerStudioSheet(
            stickerGenState = stickerGenState,
            onGenerateAnimeSticker = onGenerateAnimeSticker,
            onResetStickerGen = onResetStickerGen,
            onSendAnimeSticker = { bitmap, caption ->
                onSendAnimeSticker(bitmap, caption) {
                    showStickerStudio = false
                }
            },
            onSendQuickComfort = onSendQuickComfort,
            onDismiss = { showStickerStudio = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: DecryptedMessage,
    onApplyScene: (AmbientScene) -> Unit,
    onLongPress: () -> Unit
) {
    val hearth = LocalHearthColors.current
    val align = if (message.fromMe) Alignment.End else Alignment.Start
    val isWarmth = message.messageType == "warmth"
    val isAmbientInvite = message.messageType == "ambient_invite" && message.ambientScene != null
    val isSticker = message.messageType == "sticker" && !message.stickerB64.isNullOrBlank()

    if (isSticker) {
        val stickerBitmap = remember(message.id, message.stickerB64) {
            AnimeStickerGenerator.decodeB64Bitmap(message.stickerB64.orEmpty())
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = align
        ) {
            Column(
                horizontalAlignment = align,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress)
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFFF7F3EB),
                    border = BorderStroke(3.dp, Color.White),
                    shadowElevation = 3.dp,
                    modifier = Modifier.size(188.dp)
                ) {
                    if (stickerBitmap != null) {
                        Image(
                            bitmap = stickerBitmap.asImageBitmap(),
                            contentDescription = message.plaintext.ifBlank { "Anime sticker" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (message.plaintext.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (message.fromMe) hearth.bubbleOutgoing else hearth.bubbleIncoming,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = message.plaintext,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = hearth.safeAccent,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = formatQuietTime(message.createdAt.toDate()),
                        style = MaterialTheme.typography.bodySmall,
                        color = hearth.mutedText
                    )
                }
            }
        }
        return
    }

    val containerColor = when {
        isWarmth -> hearth.amberSoft
        message.fromMe -> hearth.bubbleOutgoing
        else -> hearth.bubbleIncoming
    }
    val borderColor = when {
        isWarmth -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        !message.decryptedOk -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val shape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (message.fromMe) 20.dp else 6.dp,
        bottomEnd = if (message.fromMe) 6.dp else 20.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = align
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 296.dp)
                .combinedClickable(
                    onClick = {
                        if (isAmbientInvite && message.ambientScene != null) {
                            onApplyScene(message.ambientScene)
                        }
                    },
                    onLongClick = onLongPress
                ),
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isWarmth) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BreathingWarmthOrb(modifier = Modifier.size(28.dp))
                        Text(
                            text = "Warmth Pulse",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isAmbientInvite && message.ambientScene != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(hearth.safeContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Listen together",
                                tint = hearth.safeAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Listen Together • ${message.ambientScene.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = hearth.safeAccent
                            )
                            Text(
                                text = "Tap to start ambient sound",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    text = message.plaintext,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (message.decryptedOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                )
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = hearth.mutedText,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = formatQuietTime(message.createdAt.toDate()),
                        style = MaterialTheme.typography.bodySmall,
                        color = hearth.mutedText
                    )
                }
            }
        }
    }
}
