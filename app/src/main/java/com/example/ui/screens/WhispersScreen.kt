package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import com.example.R
import com.example.data.DecryptedConversation
import com.example.data.FeelingMood
import com.example.data.PublicProfile
import com.example.data.UiState
import com.example.ui.components.BreathingWarmthOrb
import com.example.ui.components.E2eePillBadge
import com.example.ui.components.HearthAvatar
import com.example.ui.components.dailyGentleAffirmation
import com.example.ui.components.feelingAccentColor
import com.example.ui.components.formatQuietTime
import com.example.ui.components.greetingForTimeOfDay
import com.example.ui.theme.LocalHearthColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhispersScreen(
    conversationsState: UiState<List<DecryptedConversation>>,
    myProfile: PublicProfile?,
    peerLookupBusy: Boolean,
    provisionError: String?,
    onRetryProvision: () -> Unit,
    onOpenConversation: (DecryptedConversation) -> Unit,
    onStartChatByCode: (String, onSuccess: () -> Unit) -> Unit,
    onStartChatByPhone: (String, onNotFound: () -> Unit, onSuccess: () -> Unit) -> Unit,
    onUpdateFeeling: (FeelingMood, String, onDone: () -> Unit) -> Unit,
    onOpenSanctuary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hearth = LocalHearthColors.current
    var showNewWhisperSheet by remember { mutableStateOf(false) }
    var showShareFeelingSheet by remember { mutableStateOf(false) }
    var selectedPeerStatus by remember { mutableStateOf<DecryptedConversation?>(null) }
    var feelingNoteDraft by remember { mutableStateOf("") }
    var selectedMoodDraft by remember { mutableStateOf(FeelingMood.PEACEFUL) }
    var usePhoneTab by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var phoneNotFound by remember { mutableStateOf(false) }

    val openShareFeeling: () -> Unit = {
        selectedMoodDraft = FeelingMood.fromId(myProfile?.feelingMood)
        feelingNoteDraft = myProfile?.statusText.orEmpty()
        showShareFeelingSheet = true
    }

    val contactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val number = cursor.getString(0) ?: ""
                        if (number.isNotBlank()) {
                            phoneInput = number.take(20)
                            phoneNotFound = false
                        }
                    }
                }
            }
        }
    }

    val sendSmsInvite: (String) -> Unit = { targetPhone ->
        val code = myProfile?.friendCode.orEmpty()
        val digits = targetPhone.filter { it.isDigit() || it == '+' }
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
            putExtra(
                "sms_body",
                "Join me quietly on Hearth for encrypted chats & calm ambient soundscapes. My friend code: $code"
            )
        }
        runCatching { context.startActivity(smsIntent) }
    }

    val shareCode: () -> Unit = {
        val code = myProfile?.friendCode ?: ""
        if (code.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Connect with me privately on Hearth. My encrypted friend code is: $code"
                )
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share Hearth Friend Code"))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Minimalist Editorial Header with warm time-of-day greeting
            item {
                val firstName = myProfile?.displayName?.trim()?.substringBefore(" ").orEmpty()
                val greeting = if (firstName.isNotBlank()) "${greetingForTimeOfDay()}, $firstName" else greetingForTimeOfDay()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Quiet threads sealed on your device",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = shareCode,
                            enabled = myProfile != null,
                            modifier = Modifier.testTag("share_friend_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = "Share your Hearth Friend Code",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        E2eePillBadge(text = "AES-256-GCM • ECDH P-256")
                        if (myProfile != null) {
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = myProfile.friendCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Gentle daily affirmation banner
                    val myMood = FeelingMood.fromId(myProfile?.feelingMood)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = hearth.amberSoft.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = openShareFeeling)
                            .testTag("daily_affirmation_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BreathingWarmthOrb(modifier = Modifier.size(38.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dailyGentleAffirmation(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = myMood.comfortMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Feeling Status Strip (You + Peers)
            item {
                val peerList = (conversationsState as? UiState.Success)?.data
                    ?.filter { !it.selfConversation }
                    .orEmpty()
                val myMood = FeelingMood.fromId(myProfile?.feelingMood)
                val myMoodColor = feelingAccentColor(myMood)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "How everyone feels",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = openShareFeeling,
                            modifier = Modifier.testTag("share_feeling_cta")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share feeling")
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .width(74.dp)
                                    .clickable(onClick = openShareFeeling)
                                    .testTag("my_feeling_status_item")
                            ) {
                                Box {
                                    HearthAvatar(
                                        name = myProfile?.displayName ?: "You",
                                        avatarB64 = myProfile?.avatarB64.orEmpty(),
                                        moodRingColor = myMoodColor,
                                        size = 58.dp
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, myMoodColor),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .align(Alignment.BottomEnd)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(text = myMood.emoji, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                Text(
                                    text = "You",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = myMood.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = myMoodColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        items(peerList, key = { "mood_${it.peerUid}" }) { peer ->
                            val peerMoodColor = feelingAccentColor(peer.peerFeelingMood)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .width(74.dp)
                                    .clickable { selectedPeerStatus = peer }
                                    .testTag("peer_feeling_${peer.peerUid}")
                            ) {
                                Box {
                                    HearthAvatar(
                                        name = peer.peerDisplayName,
                                        avatarB64 = peer.peerAvatarB64,
                                        moodRingColor = peerMoodColor,
                                        size = 58.dp
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, peerMoodColor),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .align(Alignment.BottomEnd)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(text = peer.peerFeelingMood.emoji, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                Text(
                                    text = peer.peerDisplayName.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = peer.peerFeelingMood.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (provisionError != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = provisionError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onRetryProvision) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry setup",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            when (conversationsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Unable to sync whispers",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = conversationsState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is UiState.Success -> {
                    val items = conversationsState.data
                    items(items = items, key = { it.conversation.id }) { conv ->
                        ConversationCard(
                            item = conv,
                            onClick = { onOpenConversation(conv) }
                        )
                    }

                    // Show calm Sanctuary invitation card when user only has their Quiet Journal
                    val peerCount = items.count { !it.selfConversation }
                    if (peerCount == 0) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("empty_peers_card"),
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(132.dp)
                                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.img_sanctuary_hero),
                                            contentDescription = "Quiet Sanctuary window",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.05f),
                                                            MaterialTheme.colorScheme.surfaceContainer
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Feeling lonely tonight?",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Step into a quiet presence room with gentle rain and warm embers, or invite a trusted friend using your code.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = onOpenSanctuary,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("enter_sanctuary_cta")
                                            ) {
                                                Text("Sanctuary")
                                            }
                                            OutlinedButton(
                                                onClick = { showNewWhisperSheet = true },
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, hearth.safeAccent.copy(alpha = 0.5f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("add_friend_cta")
                                            ) {
                                                Text(
                                                    text = "Add Friend",
                                                    color = hearth.safeAccent
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewWhisperSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 84.dp)
                .testTag("new_whisper_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Start new encrypted whisper"
            )
        }
    }

    if (showNewWhisperSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showNewWhisperSheet = false
                phoneNotFound = false
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PersonAddAlt1,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "New Encrypted Whisper",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Segmented toggle: Friend Code | Phone Number
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !usePhoneTab,
                        onClick = {
                            usePhoneTab = false
                            phoneNotFound = false
                        },
                        label = { Text("Friend Code") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("whisper_mode_code_chip")
                    )
                    FilterChip(
                        selected = usePhoneTab,
                        onClick = { usePhoneTab = true },
                        label = { Text("Phone Number") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Phone,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("whisper_mode_phone_chip")
                    )
                }

                if (!usePhoneTab) {
                    Text(
                        text = "Enter a friend's Hearth code to fetch their public key and open an end-to-end encrypted thread.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.uppercase().take(16) },
                        label = { Text("Friend Code") },
                        placeholder = { Text("HRTH-4K9M") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("friend_code_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = shareCode,
                            enabled = myProfile != null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text("Share Mine")
                        }
                        Button(
                            onClick = {
                                onStartChatByCode(codeInput) {
                                    codeInput = ""
                                    showNewWhisperSheet = false
                                }
                            },
                            enabled = codeInput.trim().length >= 4 && !peerLookupBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("start_whisper_confirm_button")
                        ) {
                            if (peerLookupBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Open Thread")
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Connect privately using a phone number with country code. Numbers are SHA-256 hashed on your device before lookup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = {
                            phoneInput = it.take(20)
                            phoneNotFound = false
                        },
                        label = { Text("Phone Number") },
                        placeholder = { Text("+1 555 234 5678") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(16.dp),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val pickIntent = Intent(
                                        Intent.ACTION_PICK,
                                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                    )
                                    runCatching { contactPicker.launch(pickIntent) }
                                },
                                modifier = Modifier.testTag("pick_contact_phone_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Contacts,
                                    contentDescription = "Pick phone number from contacts",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phone_number_lookup_input")
                    )

                    if (phoneNotFound) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = hearth.amberSoft,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Not on Hearth yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { sendSmsInvite(phoneInput) },
                                    modifier = Modifier.testTag("send_sms_invite_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Sms,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Invite")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pickIntent = Intent(
                                    Intent.ACTION_PICK,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                )
                                runCatching { contactPicker.launch(pickIntent) }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text("Contacts")
                        }
                        Button(
                            onClick = {
                                phoneNotFound = false
                                onStartChatByPhone(
                                    phoneInput,
                                    { phoneNotFound = true },
                                    {
                                        phoneInput = ""
                                        phoneNotFound = false
                                        showNewWhisperSheet = false
                                    }
                                )
                            },
                            enabled = phoneInput.count { it.isDigit() } >= 7 && !peerLookupBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("start_whisper_phone_confirm_button")
                        ) {
                            if (peerLookupBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Find & Chat")
                            }
                        }
                    }
                }
            }
        }
    }

    // Share Feeling Bottom Sheet
    if (showShareFeelingSheet) {
        ModalBottomSheet(
            onDismissRequest = { showShareFeelingSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "How are you feeling?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = selectedMoodDraft.comfortMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FeelingMood.entries) { mood ->
                        FilterChip(
                            selected = selectedMoodDraft == mood,
                            onClick = { selectedMoodDraft = mood },
                            label = { Text("${mood.emoji} ${mood.label}") },
                            modifier = Modifier.testTag("mood_chip_${mood.id}")
                        )
                    }
                }

                OutlinedTextField(
                    value = feelingNoteDraft,
                    onValueChange = { feelingNoteDraft = it.take(80) },
                    label = { Text("Share a gentle note (optional)") },
                    placeholder = { Text("e.g. Listening to rain with warm tea") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feeling_note_input")
                )

                Button(
                    onClick = {
                        onUpdateFeeling(selectedMoodDraft, feelingNoteDraft) {
                            showShareFeelingSheet = false
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_feeling_status_button")
                ) {
                    Text("Share Feeling")
                }
            }
        }
    }

    // Peer Feeling Viewer Sheet
    selectedPeerStatus?.let { peer ->
        val peerMoodColor = feelingAccentColor(peer.peerFeelingMood)
        ModalBottomSheet(
            onDismissRequest = { selectedPeerStatus = null },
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HearthAvatar(
                    name = peer.peerDisplayName,
                    avatarB64 = peer.peerAvatarB64,
                    moodRingColor = peerMoodColor,
                    size = 76.dp
                )
                Text(
                    text = peer.peerDisplayName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = peerMoodColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, peerMoodColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "${peer.peerFeelingMood.emoji}  ${peer.peerFeelingMood.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = peerMoodColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                if (peer.peerStatusText.isNotBlank()) {
                    Text(
                        text = "\"${peer.peerStatusText}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Button(
                    onClick = {
                        selectedPeerStatus = null
                        onOpenConversation(peer)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Send a Warm Whisper")
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(
    item: DecryptedConversation,
    onClick: () -> Unit
) {
    val hearth = LocalHearthColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("conversation_card_${item.conversation.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val moodColor = if (item.selfConversation) null else feelingAccentColor(item.peerFeelingMood)
            HearthAvatar(
                name = item.peerDisplayName,
                isSelf = item.selfConversation,
                avatarB64 = item.peerAvatarB64,
                moodRingColor = moodColor,
                size = 50.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = item.peerDisplayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Encrypted",
                            tint = if (item.previewVerified) hearth.safeAccent else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = formatQuietTime(item.updatedTimestamp.toDate()),
                        style = MaterialTheme.typography.bodySmall,
                        color = hearth.mutedText
                    )
                }
                Text(
                    text = item.previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
