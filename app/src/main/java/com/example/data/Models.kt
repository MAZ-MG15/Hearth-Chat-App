package com.example.data

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import com.example.R
import com.example.audio.AmbientScene
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val friendCode: String = "",
    val darkTheme: Boolean = true,
    val defaultScene: String = "rain",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val friendCode: String = "",
    val publicKeyB64: String = "",
    val keyFingerprint: String = "",
    val statusText: String = "",
    val feelingMood: String = "peaceful",
    val avatarB64: String = "",
    val activeRoomId: String = "",
    val searchable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val createdBy: String = "",
    val lastCiphertextB64: String = "",
    val lastIvB64: String = "",
    val lastSenderUid: String = "",
    val lastMessageType: String = "text",
    val lastAmbientScene: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessage(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val ciphertextB64: String = "",
    val ivB64: String = "",
    val cipherVersion: Long = 1L,
    val messageType: String = "text",
    val ambientScene: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PresenceMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val displayName: String = "",
    val activity: String = "resting",
    val intention: String = "",
    val soundScene: String = "rain",
    val warmthCount: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// Domain / UI Models
enum class PresenceActivity(val id: String, val label: String) {
    READING("reading", "Reading"),
    WORKING("working", "Quiet Work"),
    RESTING("resting", "Resting"),
    LISTENING("listening", "Listening"),
    TEA("tea", "Tea Time");

    companion object {
        fun fromId(raw: String?): PresenceActivity =
            entries.firstOrNull { it.id == raw } ?: RESTING
    }
}

enum class FeelingMood(
    val id: String,
    val label: String,
    val emoji: String,
    val comfortMessage: String
) {
    PEACEFUL("peaceful", "Peaceful", "\uD83C\uDF43", "Glad you are resting gently today."),
    COZY("cozy", "Cozy", "\u2615", "Warm drinks & soft corners suit you."),
    HOPEFUL("hopeful", "Hopeful", "\uD83C\uDF05", "Brighter moments are quietly on their way."),
    GRATEFUL("grateful", "Grateful", "\uD83D\uDC9B", "Thank you for holding space for warmth."),
    LONELY("lonely", "Need company", "\uD83E\uDEF6", "You are not alone here—sit beside us anytime."),
    TIRED("tired", "Low battery", "\uD83C\uDF19", "It is completely okay to slow down and breathe."),
    JOYFUL("joyful", "Bright", "\u2728", "So lovely to share a spark of joy with you.");

    companion object {
        fun fromId(raw: String?): FeelingMood =
            entries.firstOrNull { it.id == raw } ?: PEACEFUL
    }
}

data class PresenceRoomInfo(
    val id: String,
    val title: String,
    val subtitle: String,
    val defaultScene: AmbientScene,
    @DrawableRes val imageRes: Int
)

object SanctuaryRooms {
    val all: List<PresenceRoomInfo> = listOf(
        PresenceRoomInfo(
            id = "rainy_window",
            title = "Rainy Window",
            subtitle = "Soft droplets & quiet companionship",
            defaultScene = AmbientScene.RAIN,
            imageRes = R.drawable.img_ambient_rain
        ),
        PresenceRoomInfo(
            id = "warm_hearth",
            title = "Warm Hearth",
            subtitle = "Amber firelight & warm tea together",
            defaultScene = AmbientScene.HEARTH,
            imageRes = R.drawable.img_ambient_hearth
        ),
        PresenceRoomInfo(
            id = "misty_pines",
            title = "Misty Pines",
            subtitle = "Steady focus beneath quiet evergreens",
            defaultScene = AmbientScene.FOREST,
            imageRes = R.drawable.img_ambient_forest
        ),
        PresenceRoomInfo(
            id = "night_sanctuary",
            title = "Late Sanctuary",
            subtitle = "Gentle low hum for sleepless hours",
            defaultScene = AmbientScene.DRONE,
            imageRes = R.drawable.img_sanctuary_hero
        )
    )

    fun byId(id: String): PresenceRoomInfo =
        all.firstOrNull { it.id == id } ?: all.first()
}

data class DecryptedConversation(
    val conversation: Conversation,
    val peerUid: String,
    val peerDisplayName: String,
    val peerPublicKeyB64: String,
    val peerFingerprint: String,
    val peerAvatarB64: String = "",
    val peerFeelingMood: FeelingMood = FeelingMood.PEACEFUL,
    val peerStatusText: String = "",
    val selfConversation: Boolean,
    val previewText: String,
    val previewVerified: Boolean,
    val updatedTimestamp: Timestamp
)

data class DecryptedMessage(
    val id: String,
    val senderUid: String,
    val fromMe: Boolean,
    val plaintext: String,
    val stickerB64: String? = null,
    val decryptedOk: Boolean,
    val messageType: String,
    val ambientScene: AmbientScene?,
    val createdAt: Timestamp
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
