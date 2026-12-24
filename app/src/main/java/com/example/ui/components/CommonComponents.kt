package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.ai.AnimeStickerGenerator
import com.example.audio.AmbientMixState
import com.example.data.FeelingMood
import com.example.ui.theme.LocalHearthColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun BreathingWarmthOrb(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = LocalHearthColors.current.safeAccent
) {
    val transition = rememberInfiniteTransition(label = "warmth_orb")
    val pulse by transition.animateFloat(
        initialValue = if (active) 0.78f else 0.65f,
        targetValue = if (active) 1.0f else 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (active) 4200 else 6500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )
    val drift by transition.animateFloat(
        initialValue = -0.06f,
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_drift"
    )

    Canvas(modifier = modifier) {
        val minDim = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerRadius = minDim * 0.49f * pulse
        val midRadius = minDim * 0.34f * (0.94f + 0.06f * pulse)
        val coreRadius = minDim * 0.19f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.28f),
                    secondaryColor.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(center.x + minDim * drift, center.y),
                radius = outerRadius
            ),
            radius = outerRadius,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.46f),
                    primaryColor.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = center,
                radius = midRadius
            ),
            radius = midRadius,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF3DF).copy(alpha = 0.90f),
                    primaryColor.copy(alpha = 0.85f),
                    primaryColor.copy(alpha = 0.15f)
                ),
                center = center,
                radius = coreRadius
            ),
            radius = coreRadius,
            center = center
        )
    }
}

@Composable
fun E2eePillBadge(
    text: String = "E2EE Verified",
    modifier: Modifier = Modifier
) {
    val hearth = LocalHearthColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(100.dp),
        color = hearth.safeContainer,
        border = BorderStroke(1.dp, hearth.safeAccent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "End-to-end encrypted",
                tint = hearth.safeAccent,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = hearth.safeAccent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SafetyIdenticonGrid(
    bits: List<Boolean>,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp
) {
    val accent = LocalHearthColors.current.safeAccent
    val warm = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            val cols = 5
            val gap = this.size.minDimension * 0.08f
            val cellSize = (this.size.minDimension - gap * (cols - 1)) / cols
            for (i in 0 until minOf(25, bits.size)) {
                val r = i / 5
                val c = i % 5
                val filled = bits[i]
                val color = when {
                    !filled -> Color.Transparent
                    (r + c) % 3 == 0 -> warm.copy(alpha = 0.88f)
                    else -> accent.copy(alpha = 0.90f)
                }
                if (filled) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(c * (cellSize + gap), r * (cellSize + gap)),
                        size = Size(cellSize, cellSize),
                        cornerRadius = CornerRadius(cellSize * 0.25f, cellSize * 0.25f)
                    )
                }
            }
        }
    }
}

@Composable
fun HearthAvatar(
    name: String,
    isSelf: Boolean = false,
    avatarB64: String = "",
    moodRingColor: Color? = null,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val hearth = LocalHearthColors.current
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "H"
    val bgColor = if (isSelf) hearth.amberSoft else hearth.safeContainer
    val fgColor = if (isSelf) MaterialTheme.colorScheme.primary else hearth.safeAccent
    val shape = RoundedCornerShape(size * 0.34f)
    val bitmap = remember(avatarB64) {
        if (avatarB64.isBlank()) null else AnimeStickerGenerator.decodeB64Bitmap(avatarB64)
    }

    val ringModifier = if (moodRingColor != null) {
        Modifier
            .border(2.dp, moodRingColor, shape)
            .padding(2.5.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .then(ringModifier)
            .clip(shape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "$name profile picture",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            isSelf -> {
                Icon(
                    imageVector = Icons.Rounded.SelfImprovement,
                    contentDescription = "Quiet Journal",
                    tint = fgColor,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
            else -> {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = fgColor
                )
            }
        }
    }
}

@Composable
fun feelingAccentColor(mood: FeelingMood): Color {
    val hearth = LocalHearthColors.current
    return when (mood) {
        FeelingMood.PEACEFUL -> hearth.safeAccent
        FeelingMood.COZY -> MaterialTheme.colorScheme.primary
        FeelingMood.HOPEFUL -> Color(0xFFF3B57E)
        FeelingMood.GRATEFUL -> Color(0xFFE9C46A)
        FeelingMood.LONELY -> Color(0xFF9FB8D6)
        FeelingMood.TIRED -> Color(0xFFA79BC2)
        FeelingMood.JOYFUL -> hearth.warmthAccent
    }
}

fun greetingForTimeOfDay(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Quiet night"
    }
}

fun dailyGentleAffirmation(): String {
    val messages = listOf(
        "You don't have to carry everything alone tonight.",
        "A slow breath is enough for this moment.",
        "Small warmth travels further than you know.",
        "Someone out there is glad you're here.",
        "Rest is not earned—it is yours to take.",
        "Be gentle with your pace today.",
        "Even quiet rooms hold good company."
    )
    val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    return messages[dayOfYear % messages.size]
}

@Composable
fun FloatingAmbientBar(
    ambientState: AmbientMixState,
    onTogglePlay: () -> Unit,
    onOpenSanctuary: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = ambientState.playing,
        enter = fadeIn(tween(260)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(220)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clickable(onClick = onOpenSanctuary)
                .testTag("floating_ambient_bar"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(LocalHearthColors.current.amberSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Playing ambient audio",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ambientState.activeScene.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val timerHint = if (ambientState.sleepTimerMinutes != null && ambientState.remainingSeconds > 0) {
                        val m = ambientState.remainingSeconds / 60
                        val s = ambientState.remainingSeconds % 60
                        "Sleep in ${m}:%02d".format(s)
                    } else {
                        "Sanctuary soundscape active"
                    }
                    Text(
                        text = timerHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.testTag("mini_ambient_toggle_button")
                ) {
                    AnimatedContent(targetState = ambientState.playing, label = "play_icon") { isPlaying ->
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause ambient sound" else "Play ambient sound",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

fun formatQuietTime(date: Date): String {
    val now = Date()
    val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    return if (dayFmt.format(now) == dayFmt.format(date)) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    }
}
