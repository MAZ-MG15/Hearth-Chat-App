package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AmbientMixState
import com.example.audio.AmbientScene
import com.example.data.PresenceActivity
import com.example.data.PresenceMember
import com.example.data.PresenceRoomInfo
import com.example.data.SanctuaryRooms
import com.example.data.UiState
import com.example.ui.components.BreathingWarmthOrb
import com.example.ui.components.HearthAvatar
import com.example.ui.theme.LocalHearthColors

@Composable
fun SanctuaryScreen(
    currentUserId: String,
    ambientState: AmbientMixState,
    selectedRoomId: String,
    seatedRoomId: String?,
    selectedActivity: PresenceActivity,
    intentionDraft: String,
    roomMembersState: UiState<List<PresenceMember>>,
    onTogglePlay: () -> Unit,
    onSelectScene: (AmbientScene) -> Unit,
    onUpdateLayer: (rain: Float?, hearth: Float?, forest: Float?, drone: Float?, master: Float?) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onSelectRoom: (String) -> Unit,
    onSelectActivity: (PresenceActivity) -> Unit,
    onIntentionChange: (String) -> Unit,
    onSitInRoom: () -> Unit,
    onLeaveRoom: () -> Unit,
    onSendWarmth: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hearth = LocalHearthColors.current
    val selectedRoom = SanctuaryRooms.byId(selectedRoomId)
    val isSeatedHere = seatedRoomId == selectedRoomId

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Editorial Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Sanctuary",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Warm ambient sound & silent company so you never feel alone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Hero Now-Playing Breathing Orb Card
        item {
            val heroRes = when (ambientState.activeScene) {
                AmbientScene.RAIN -> R.drawable.img_ambient_rain
                AmbientScene.HEARTH -> R.drawable.img_ambient_hearth
                AmbientScene.FOREST -> R.drawable.img_ambient_forest
                AmbientScene.DRONE -> R.drawable.img_sanctuary_hero
            }
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    Image(
                        painter = painterResource(id = heroRes),
                        contentDescription = ambientState.activeScene.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Black.copy(alpha = 0.65f),
                                        Color.Black.copy(alpha = 0.86f)
                                    )
                                )
                            )
                    )
                    BreathingWarmthOrb(
                        active = ambientState.playing,
                        modifier = Modifier
                            .size(116.dp)
                            .align(Alignment.CenterEnd)
                            .padding(end = 18.dp, bottom = 12.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = if (ambientState.playing) "PLAYING LOCALLY" else "PAUSED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ambientState.playing) Color(0xFFF6C69B) else Color(0xFFD0D8D5),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ambientState.activeScene.label,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color(0xFFF6F1E7)
                                )
                                Text(
                                    text = ambientState.activeScene.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFDAD3C6)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Surface(
                                onClick = onTogglePlay,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(56.dp)
                                    .testTag("sanctuary_play_toggle")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (ambientState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (ambientState.playing) "Pause soundscape" else "Play soundscape",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scene Preset Row
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Soundscapes",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(AmbientScene.entries) { scene ->
                        val selected = ambientState.activeScene == scene
                        val bg by animateColorAsState(
                            if (selected) hearth.amberSoft else MaterialTheme.colorScheme.surfaceContainer,
                            label = "scene_bg"
                        )
                        Surface(
                            onClick = { onSelectScene(scene) },
                            shape = RoundedCornerShape(18.dp),
                            color = bg,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("scene_chip_${scene.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = scene.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Layer Mixer Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Blend Your Sanctuary",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SoundLayerSlider("Soft Rain", ambientState.rainVolume) { onUpdateLayer(it, null, null, null, null) }
                    SoundLayerSlider("Hearth Fire", ambientState.hearthVolume) { onUpdateLayer(null, it, null, null, null) }
                    SoundLayerSlider("Pine Breeze", ambientState.forestVolume) { onUpdateLayer(null, null, it, null, null) }
                    SoundLayerSlider("Warm Hum", ambientState.droneVolume) { onUpdateLayer(null, null, null, it, null) }

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Timer,
                            contentDescription = "Sleep timer",
                            tint = hearth.safeAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (ambientState.sleepTimerMinutes != null && ambientState.remainingSeconds > 0) {
                                "Gentle fade in ${ambientState.remainingSeconds / 60}:%02d".format(ambientState.remainingSeconds % 60)
                            } else {
                                "Sleep timer"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = hearth.safeAccent
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val options: List<Int?> = listOf(null, 15, 30, 60)
                        items(options) { mins ->
                            FilterChip(
                                selected = ambientState.sleepTimerMinutes == mins,
                                onClick = { onSetSleepTimer(mins) },
                                label = { Text(if (mins == null) "Off" else "${mins}m") }
                            )
                        }
                    }
                }
            }
        }

        // Quiet Presence Rooms (Body-Doubling)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quiet Presence Rooms",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Sit silently alongside real people doing their own thing. No chat pressure—just warm companionship.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(SanctuaryRooms.all) { room ->
                        PresenceRoomCard(
                            room = room,
                            selected = room.id == selectedRoomId,
                            seated = room.id == seatedRoomId,
                            onClick = { onSelectRoom(room.id) }
                        )
                    }
                }
            }
        }

        // Seat Check-In Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedRoom.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = selectedRoom.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSeatedHere) {
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = hearth.safeContainer
                            ) {
                                Text(
                                    text = "Seated",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hearth.safeAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PresenceActivity.entries) { act ->
                            FilterChip(
                                selected = selectedActivity == act,
                                onClick = { onSelectActivity(act) },
                                label = { Text(act.label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = intentionDraft,
                        onValueChange = onIntentionChange,
                        label = { Text("Quiet note (optional)") },
                        placeholder = { Text("e.g. Reading a few pages with tea") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("presence_intention_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onSitInRoom,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sit_in_room_button")
                        ) {
                            Text(if (isSeatedHere) "Update Seat" else "Sit Quietly Here")
                        }
                        if (isSeatedHere) {
                            OutlinedButton(
                                onClick = onLeaveRoom,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("leave_room_button")
                            ) {
                                Text("Leave")
                            }
                        }
                    }
                }
            }
        }

        // Who is sitting quietly right now
        item {
            Text(
                text = "Here With You",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        when (roomMembersState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Text(
                        text = roomMembersState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            is UiState.Success -> {
                val members = roomMembersState.data
                if (members.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BreathingWarmthOrb(modifier = Modifier.size(64.dp), active = ambientState.playing)
                                Text(
                                    text = "A peaceful empty seat awaits.",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Take the first seat and let others know you're here quietly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(items = members, key = { it.userId }) { member ->
                        val isMe = member.userId == currentUserId
                        val act = PresenceActivity.fromId(member.activity)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HearthAvatar(
                                    name = member.displayName,
                                    isSelf = isMe,
                                    size = 44.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isMe) "${member.displayName} (You)" else member.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val detail = if (member.intention.isNotBlank()) {
                                        "${act.label} • ${member.intention}"
                                    } else {
                                        act.label
                                    }
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (member.warmthCount > 0) {
                                        Text(
                                            text = "${member.warmthCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = hearth.warmthAccent,
                                            modifier = Modifier.padding(end = 2.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onSendWarmth(member.userId) },
                                        modifier = Modifier.testTag("warmth_seat_${member.userId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Favorite,
                                            contentDescription = "Send warmth to ${member.displayName}",
                                            tint = hearth.warmthAccent,
                                            modifier = Modifier.size(20.dp)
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

@Composable
private fun SoundLayerSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        )
    }
}

@Composable
private fun PresenceRoomCard(
    room: PresenceRoomInfo,
    selected: Boolean,
    seated: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(172.dp)
            .height(118.dp)
            .clickable(onClick = onClick)
            .testTag("presence_room_card_${room.id}"),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = room.imageRes),
                contentDescription = room.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.12f),
                                Color.Black.copy(alpha = 0.78f)
                            )
                        )
                    )
            )
            if (seated) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "HERE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = room.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFF6F1E7),
                    maxLines = 1
                )
                Text(
                    text = room.defaultScene.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD9D0C3),
                    maxLines = 1
                )
            }
        }
    }
}
