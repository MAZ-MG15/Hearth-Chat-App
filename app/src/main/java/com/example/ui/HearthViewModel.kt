package com.example.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AnimeStickerGenerator
import com.example.ai.AnimeStickerStyle
import com.example.ai.StickerGenState
import com.example.audio.AmbientMixState
import com.example.audio.AmbientScene
import com.example.audio.AmbientSoundEngine
import com.example.data.Conversation
import com.example.data.DecryptedConversation
import com.example.data.DecryptedMessage
import com.example.data.FeelingMood
import com.example.data.HearthRepository
import com.example.data.PresenceActivity
import com.example.data.PresenceMember
import com.example.data.PublicProfile
import com.example.data.SanctuaryRooms
import com.example.data.UiState
import com.example.data.UserSettings
import com.example.security.IdentityKeyInfo
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.crypto.SecretKey

data class ActiveChatSession(
    val conversationId: String,
    val memberUids: List<String>,
    val peerUid: String,
    val peerDisplayName: String,
    val peerPublicKeyB64: String,
    val peerFingerprint: String,
    val peerAvatarB64: String = "",
    val peerFeelingMood: FeelingMood = FeelingMood.PEACEFUL,
    val selfConversation: Boolean,
    val sessionKey: SecretKey,
    val safetyNumber: String,
    val identiconBits: List<Boolean>
)

@OptIn(ExperimentalCoroutinesApi::class)
class HearthViewModel(
    private val repository: HearthRepository,
    val currentUserId: String,
    private val initialDisplayName: String
) : ViewModel() {

    val ambientEngine = AmbientSoundEngine()
    val ambientState: StateFlow<AmbientMixState> = ambientEngine.state
    private val stickerGenerator = AnimeStickerGenerator()

    private val _stickerGenState = MutableStateFlow<StickerGenState>(StickerGenState.Idle)
    val stickerGenState: StateFlow<StickerGenState> = _stickerGenState.asStateFlow()

    private val _identityKey = MutableStateFlow<IdentityKeyInfo?>(null)
    val identityKey: StateFlow<IdentityKeyInfo?> = _identityKey.asStateFlow()

    private val _provisionError = MutableStateFlow<String?>(null)
    val provisionError: StateFlow<String?> = _provisionError.asStateFlow()

    private val _selectedRoomId = MutableStateFlow(SanctuaryRooms.all.first().id)
    val selectedRoomId: StateFlow<String> = _selectedRoomId.asStateFlow()

    private val _seatedRoomId = MutableStateFlow<String?>(null)
    val seatedRoomId: StateFlow<String?> = _seatedRoomId.asStateFlow()

    private val _selectedActivity = MutableStateFlow(PresenceActivity.RESTING)
    val selectedActivity: StateFlow<PresenceActivity> = _selectedActivity.asStateFlow()

    private val _intentionDraft = MutableStateFlow("")
    val intentionDraft: StateFlow<String> = _intentionDraft.asStateFlow()

    private val _activeChat = MutableStateFlow<ActiveChatSession?>(null)
    val activeChat: StateFlow<ActiveChatSession?> = _activeChat.asStateFlow()

    private val _peerLookupBusy = MutableStateFlow(false)
    val peerLookupBusy: StateFlow<Boolean> = _peerLookupBusy.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _warmthPulseTick = MutableStateFlow(0L)
    val warmthPulseTick: StateFlow<Long> = _warmthPulseTick.asStateFlow()

    private val _profileRefreshTick = MutableStateFlow(0L)

    val userSettings: StateFlow<UserSettings?> = repository.observeUserSettings(currentUserId)
        .catch { error ->
            unwrapOrThrow(error, "settings")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val myProfile: StateFlow<PublicProfile?> = repository.observeMyProfile(currentUserId)
        .catch { error ->
            unwrapOrThrow(error, "profile")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val rawConversations: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapOrThrow(error, "conversations")
                emit(UiState.Error(root.message ?: "Unable to load encrypted conversations."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val conversationsState: StateFlow<UiState<List<DecryptedConversation>>> =
        combine(rawConversations, _identityKey, _profileRefreshTick) { state, keyInfo, _ ->
            when (state) {
                is UiState.Loading -> UiState.Loading
                is UiState.Error -> UiState.Error(state.message)
                is UiState.Success -> {
                    val decrypted = state.data.map { conv ->
                        decryptConversationSummary(conv, keyInfo)
                    }
                    UiState.Success(decrypted)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val chatMessagesState: StateFlow<UiState<List<DecryptedMessage>>> =
        _activeChat.flatMapLatest { session ->
            if (session == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(session.conversationId, currentUserId)
                    .map<List<com.example.data.EncryptedMessage>, UiState<List<DecryptedMessage>>> { rawList ->
                        val items = rawList.map { msg ->
                            val decoded = runCatching {
                                repository.crypto.decrypt(msg.ciphertextB64, msg.ivB64, session.sessionKey)
                            }
                            val ok = decoded.isSuccess
                            val rawText = decoded.getOrElse { "Encrypted with an earlier key" }
                            val isSticker = ok && msg.messageType == "sticker" && rawText.contains(STICKER_DELIMITER)
                            val caption = if (isSticker) rawText.substringBefore(STICKER_DELIMITER).trim() else rawText
                            val stickerB64 = if (isSticker) rawText.substringAfter(STICKER_DELIMITER).trim().takeIf { it.isNotBlank() } else null
                            DecryptedMessage(
                                id = msg.id,
                                senderUid = msg.senderUid,
                                fromMe = msg.senderUid == currentUserId,
                                plaintext = caption,
                                stickerB64 = stickerB64,
                                decryptedOk = ok,
                                messageType = msg.messageType,
                                ambientScene = msg.ambientScene.takeIf { it.isNotBlank() }?.let { AmbientScene.fromId(it) },
                                createdAt = msg.createdAt ?: Timestamp.now()
                            )
                        }
                        UiState.Success(items)
                    }
                    .catch { error ->
                        val root = unwrapOrThrow(error, "messages")
                        emit(UiState.Error(root.message ?: "Unable to load encrypted messages."))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val roomMembersState: StateFlow<UiState<List<PresenceMember>>> =
        _selectedRoomId.flatMapLatest { roomId ->
            repository.observeRoomMembers(roomId, currentUserId)
                .map<List<PresenceMember>, UiState<List<PresenceMember>>> { UiState.Success(it) }
                .catch { error ->
                    val root = unwrapOrThrow(error, "presence")
                    emit(UiState.Error(root.message ?: "Unable to observe quiet room."))
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        provisionIdentity()
    }

    fun provisionIdentity() {
        viewModelScope.launch {
            _provisionError.value = null
            val res = repository.ensureUserProvisioned(initialDisplayName)
            res.onSuccess { keyInfo ->
                _identityKey.value = keyInfo
            }.onFailure { err ->
                _provisionError.value = err.message ?: "Could not initialize encrypted vault."
            }
        }
    }

    private suspend fun decryptConversationSummary(
        conv: Conversation,
        keyInfo: IdentityKeyInfo?
    ): DecryptedConversation {
        val isSelf = conv.memberUids.size <= 1 || conv.memberUids.all { it == currentUserId }
        val peerUid = if (isSelf) currentUserId else conv.memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        val peerProfile = if (isSelf) {
            keyInfo?.let {
                PublicProfile(
                    userId = currentUserId,
                    displayName = "Quiet Journal",
                    publicKeyB64 = it.publicKeyB64,
                    keyFingerprint = it.fingerprint
                )
            }
        } else {
            repository.getPublicProfile(peerUid)
        }

        val fallbackName = if (isSelf) "Quiet Journal" else conv.memberNames[peerUid] ?: "Friend"
        val peerName = if (isSelf) "Quiet Journal" else (peerProfile?.displayName?.ifBlank { fallbackName } ?: fallbackName)

        var preview = if (isSelf) "Your private encrypted journal" else "Start a quiet encrypted whisper"
        var verified = true

        if (conv.lastCiphertextB64.isNotBlank() && conv.lastIvB64.isNotBlank() && keyInfo != null && peerProfile != null && peerProfile.publicKeyB64.isNotBlank()) {
            val dec = runCatching {
                val key = repository.crypto.deriveSessionKey(
                    myUid = currentUserId,
                    peerUid = peerUid,
                    myPrivateKey = keyInfo.keyPair.private,
                    peerPublicKeyB64 = peerProfile.publicKeyB64
                )
                repository.crypto.decrypt(conv.lastCiphertextB64, conv.lastIvB64, key)
            }
            if (dec.isSuccess) {
                val prefix = when (conv.lastMessageType) {
                    "warmth" -> "Warmth: "
                    "ambient_invite" -> "Ambient: "
                    "sticker" -> "Sticker: "
                    else -> ""
                }
                preview = prefix + dec.getOrThrow()
                verified = true
            } else {
                preview = "Encrypted with a previous key"
                verified = false
            }
        }

        val resolvedProfile = if (isSelf) myProfile.value else peerProfile
        return DecryptedConversation(
            conversation = conv,
            peerUid = peerUid,
            peerDisplayName = peerName,
            peerPublicKeyB64 = peerProfile?.publicKeyB64.orEmpty(),
            peerFingerprint = peerProfile?.keyFingerprint.orEmpty(),
            peerAvatarB64 = resolvedProfile?.avatarB64.orEmpty(),
            peerFeelingMood = FeelingMood.fromId(resolvedProfile?.feelingMood),
            peerStatusText = resolvedProfile?.statusText.orEmpty(),
            selfConversation = isSelf,
            previewText = preview,
            previewVerified = verified,
            updatedTimestamp = conv.updatedAt ?: conv.createdAt ?: Timestamp.now()
        )
    }

    fun openConversation(item: DecryptedConversation) {
        viewModelScope.launch {
            val keyInfo = _identityKey.value ?: repository.crypto.getOrCreateIdentityKey(currentUserId).also {
                _identityKey.value = it
            }
            val peerPub = item.peerPublicKeyB64.ifBlank {
                repository.getPublicProfile(item.peerUid, forceRefresh = true)?.publicKeyB64.orEmpty()
            }
            if (peerPub.isBlank()) {
                _snackbarEvents.tryEmit("Unable to retrieve peer's public encryption key yet.")
                return@launch
            }
            val sessionKey = runCatching {
                repository.crypto.deriveSessionKey(
                    myUid = currentUserId,
                    peerUid = item.peerUid,
                    myPrivateKey = keyInfo.keyPair.private,
                    peerPublicKeyB64 = peerPub
                )
            }.getOrElse {
                _snackbarEvents.tryEmit("Could not establish encrypted session.")
                return@launch
            }
            val safetyNumber = repository.crypto.computeSafetyNumber(keyInfo.publicKeyB64, peerPub)
            val identicon = repository.crypto.computeIdenticonBits(keyInfo.publicKeyB64, peerPub)
            _activeChat.value = ActiveChatSession(
                conversationId = item.conversation.id,
                memberUids = item.conversation.memberUids,
                peerUid = item.peerUid,
                peerDisplayName = item.peerDisplayName,
                peerPublicKeyB64 = peerPub,
                peerFingerprint = item.peerFingerprint.ifBlank {
                    repository.crypto.formatFingerprint(repository.crypto.decodePublicKey(peerPub).encoded)
                },
                peerAvatarB64 = item.peerAvatarB64,
                peerFeelingMood = item.peerFeelingMood,
                selfConversation = item.selfConversation,
                sessionKey = sessionKey,
                safetyNumber = safetyNumber,
                identiconBits = identicon
            )
        }
    }

    fun closeConversation() {
        _activeChat.value = null
    }

    private suspend fun openPeerConversation(peer: PublicProfile, onSuccess: () -> Unit) {
        val myName = userSettings.value?.displayName ?: initialDisplayName.ifBlank { "Friend" }
        val convRes = repository.startEncryptedConversation(myName, peer)
        convRes.onSuccess { convId ->
            val keyInfo = _identityKey.value ?: repository.crypto.getOrCreateIdentityKey(currentUserId).also {
                _identityKey.value = it
            }
            val isSelf = peer.userId == currentUserId
            val sessionKey = repository.crypto.deriveSessionKey(
                myUid = currentUserId,
                peerUid = peer.userId,
                myPrivateKey = keyInfo.keyPair.private,
                peerPublicKeyB64 = peer.publicKeyB64
            )
            val safetyNumber = repository.crypto.computeSafetyNumber(keyInfo.publicKeyB64, peer.publicKeyB64)
            val identicon = repository.crypto.computeIdenticonBits(keyInfo.publicKeyB64, peer.publicKeyB64)
            _activeChat.value = ActiveChatSession(
                conversationId = convId,
                memberUids = if (isSelf) listOf(currentUserId) else listOf(currentUserId, peer.userId).sorted(),
                peerUid = peer.userId,
                peerDisplayName = if (isSelf) "Quiet Journal" else peer.displayName,
                peerPublicKeyB64 = peer.publicKeyB64,
                peerFingerprint = peer.keyFingerprint,
                peerAvatarB64 = peer.avatarB64,
                peerFeelingMood = FeelingMood.fromId(peer.feelingMood),
                selfConversation = isSelf,
                sessionKey = sessionKey,
                safetyNumber = safetyNumber,
                identiconBits = identicon
            )
            onSuccess()
        }.onFailure { err ->
            _snackbarEvents.tryEmit(err.message ?: "Failed to create encrypted conversation.")
        }
    }

    fun startChatByFriendCode(code: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _peerLookupBusy.value = true
            val foundRes = repository.findProfileByFriendCode(code)
            foundRes.onSuccess { peer ->
                openPeerConversation(peer, onSuccess)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Friend code not found.")
            }
            _peerLookupBusy.value = false
        }
    }

    fun startChatByPhoneNumber(phone: String, onNotFound: () -> Unit = {}, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _peerLookupBusy.value = true
            val foundRes = repository.findProfileByPhoneNumber(phone)
            foundRes.onSuccess { peer ->
                openPeerConversation(peer, onSuccess)
            }.onFailure { err ->
                if (err is NoSuchElementException) {
                    onNotFound()
                }
                _snackbarEvents.tryEmit(err.message ?: "No account linked to that number.")
            }
            _peerLookupBusy.value = false
        }
    }

    fun linkPhoneNumber(rawPhone: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val prevHash = userSettings.value?.phoneHash.orEmpty()
            repository.linkPhoneNumber(rawPhone, prevHash)
                .onSuccess { saved ->
                    _snackbarEvents.tryEmit("Phone number $saved linked privately.")
                    onDone()
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not link phone number.")
                }
        }
    }

    fun unlinkPhoneNumber() {
        viewModelScope.launch {
            val currHash = userSettings.value?.phoneHash.orEmpty()
            repository.unlinkPhoneNumber(currHash)
                .onSuccess {
                    _snackbarEvents.tryEmit("Phone number removed from discovery.")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not remove phone number.")
                }
        }
    }

    fun sendMessage(text: String, messageType: String = "text", ambientScene: AmbientScene? = null) {
        val session = _activeChat.value ?: return
        viewModelScope.launch {
            val res = repository.sendEncryptedMessage(
                convId = session.conversationId,
                memberUids = session.memberUids,
                sessionKey = session.sessionKey,
                plaintext = text,
                messageType = messageType,
                ambientScene = ambientScene
            )
            res.onSuccess {
                if (messageType == "warmth") {
                    _warmthPulseTick.value = System.currentTimeMillis()
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Message could not be sent.")
            }
        }
    }

    fun sendWarmthInChat() {
        sendMessage("Sending you a quiet moment of warmth.", messageType = "warmth")
    }

    fun shareAmbientInChat(scene: AmbientScene) {
        sendMessage("Come listen to ${scene.label} together.", messageType = "ambient_invite", ambientScene = scene)
        ambientEngine.applyScene(scene, autoPlay = true)
    }

    fun generateAnimeSticker(sourceBitmap: Bitmap, style: AnimeStickerStyle) {
        viewModelScope.launch {
            _stickerGenState.value = StickerGenState.Generating
            val res = stickerGenerator.transformToAnimeSticker(sourceBitmap, style)
            res.onSuccess { stickerBitmap ->
                _stickerGenState.value = StickerGenState.Ready(stickerBitmap, style)
            }.onFailure { err ->
                _stickerGenState.value = StickerGenState.Error(
                    err.message ?: "Could not create anime sticker. Please try again."
                )
            }
        }
    }

    fun resetStickerGen() {
        _stickerGenState.value = StickerGenState.Idle
    }

    fun sendAnimeSticker(bitmap: Bitmap, caption: String, onDone: () -> Unit = {}) {
        val session = _activeChat.value ?: return
        viewModelScope.launch {
            val encodedB64 = AnimeStickerGenerator.encodeStickerForE2ee(bitmap)
            val safeCaption = caption.trim().ifBlank { "Made you an anime sticker" }.take(120)
            val payload = "$safeCaption$STICKER_DELIMITER$encodedB64"
            val res = repository.sendEncryptedMessage(
                convId = session.conversationId,
                memberUids = session.memberUids,
                sessionKey = session.sessionKey,
                plaintext = payload,
                messageType = "sticker",
                previewOverride = safeCaption
            )
            res.onSuccess {
                _stickerGenState.value = StickerGenState.Idle
                _warmthPulseTick.value = System.currentTimeMillis()
                _snackbarEvents.tryEmit("Encrypted anime sticker sent.")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not send sticker.")
            }
        }
    }

    fun sendQuickComfortSticker(label: String, note: String) {
        sendMessage("$label — $note", messageType = "warmth")
    }

    fun updateAvatar(bitmap: Bitmap?) {
        viewModelScope.launch {
            val b64 = if (bitmap == null) {
                ""
            } else {
                AnimeStickerGenerator.encodeCompactJpegB64(bitmap, targetSize = 160, quality = 72)
            }
            repository.updateAvatar(b64)
                .onSuccess {
                    _profileRefreshTick.value = System.currentTimeMillis()
                    _snackbarEvents.tryEmit(if (bitmap == null) "Profile photo removed." else "Profile photo updated.")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not update profile photo.")
                }
        }
    }

    fun updateFeelingStatus(mood: FeelingMood, note: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateFeelingStatus(mood, note)
                .onSuccess {
                    _profileRefreshTick.value = System.currentTimeMillis()
                    _snackbarEvents.tryEmit("Feeling shared: ${mood.emoji} ${mood.label}")
                    onDone()
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not share feeling.")
                }
        }
    }

    fun deleteMessage(messageId: String) {
        val session = _activeChat.value ?: return
        viewModelScope.launch {
            repository.deleteMessage(session.conversationId, messageId)
                .onFailure { _snackbarEvents.tryEmit("Could not remove message.") }
        }
    }

    fun selectRoom(roomId: String, syncAudio: Boolean = false) {
        _selectedRoomId.value = roomId
        if (syncAudio) {
            val room = SanctuaryRooms.byId(roomId)
            ambientEngine.applyScene(room.defaultScene, autoPlay = true)
        }
    }

    fun updateActivity(activity: PresenceActivity) {
        _selectedActivity.value = activity
        val seated = _seatedRoomId.value
        if (seated == _selectedRoomId.value) {
            sitInSelectedRoom(syncAudio = false)
        }
    }

    fun updateIntentionDraft(value: String) {
        _intentionDraft.value = value.take(80)
    }

    fun sitInSelectedRoom(syncAudio: Boolean = true) {
        val roomId = _selectedRoomId.value
        val room = SanctuaryRooms.byId(roomId)
        val prevRoom = _seatedRoomId.value
        val displayName = userSettings.value?.displayName ?: initialDisplayName.ifBlank { "Friend" }
        val scene = if (syncAudio) room.defaultScene else ambientState.value.activeScene
        if (syncAudio) {
            ambientEngine.applyScene(scene, autoPlay = true)
        }
        viewModelScope.launch {
            if (prevRoom != null && prevRoom != roomId) {
                repository.leavePresenceRoom(prevRoom)
            }
            val res = repository.joinOrUpdatePresenceRoom(
                roomId = roomId,
                displayName = displayName,
                activity = _selectedActivity.value,
                intention = _intentionDraft.value,
                scene = scene
            )
            res.onSuccess {
                _seatedRoomId.value = roomId
                _warmthPulseTick.value = System.currentTimeMillis()
                _snackbarEvents.tryEmit("You are seated quietly in ${room.title}.")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not enter quiet room.")
            }
        }
    }

    fun leaveCurrentRoom() {
        val roomId = _seatedRoomId.value ?: return
        viewModelScope.launch {
            repository.leavePresenceRoom(roomId)
                .onSuccess {
                    _seatedRoomId.value = null
                    _snackbarEvents.tryEmit("Stepped out quietly. Come back anytime.")
                }
                .onFailure { _snackbarEvents.tryEmit("Could not leave room right now.") }
        }
    }

    fun sendRoomWarmth(targetUid: String) {
        val roomId = _selectedRoomId.value
        viewModelScope.launch {
            repository.sendRoomWarmth(roomId, targetUid)
                .onSuccess {
                    _warmthPulseTick.value = System.currentTimeMillis()
                    _snackbarEvents.tryEmit("Sent a gentle warmth glow.")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not send warmth right now.")
                }
        }
    }

    fun updatePreferences(
        displayName: String,
        statusText: String,
        darkTheme: Boolean,
        defaultScene: AmbientScene
    ) {
        viewModelScope.launch {
            repository.updatePreferences(displayName, statusText, darkTheme, defaultScene)
                .onSuccess {
                    _snackbarEvents.tryEmit("Sanctuary preferences saved.")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not save preferences.")
                }
        }
    }

    fun toggleTheme() {
        val curr = userSettings.value ?: return
        updatePreferences(
            displayName = curr.displayName,
            statusText = myProfile.value?.statusText.orEmpty(),
            darkTheme = !curr.darkTheme,
            defaultScene = AmbientScene.fromId(curr.defaultScene)
        )
    }

    fun rotateIdentityKey() {
        viewModelScope.launch {
            repository.rotateIdentityKey()
                .onSuccess { newKey ->
                    _identityKey.value = newKey
                    _activeChat.value = null
                    _snackbarEvents.tryEmit("Identity key rotated & published.")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Key rotation failed.")
                }
        }
    }

    suspend fun cleanupBeforeSignOut() {
        ambientEngine.release()
        _seatedRoomId.value?.let { roomId ->
            runCatching { repository.leavePresenceRoom(roomId) }
            _seatedRoomId.value = null
        }
    }

    private fun unwrapOrThrow(error: Throwable, tag: String): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w("HearthVM", "Error observing $tag", root)
        return root
    }

    override fun onCleared() {
        super.onCleared()
        ambientEngine.release()
    }

    companion object {
        const val STICKER_DELIMITER = "\nDATA:"
    }
}
