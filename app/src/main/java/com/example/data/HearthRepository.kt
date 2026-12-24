package com.example.data

import android.content.Context
import com.example.R
import com.example.audio.AmbientScene
import com.example.security.HearthCrypto
import com.example.security.IdentityKeyInfo
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

class HearthRepository(
    private val db: FirebaseFirestore,
    val crypto: HearthCrypto,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        crypto = HearthCrypto(context.applicationContext)
    )

    private val profileCache = ConcurrentHashMap<String, PublicProfile>()

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing Hearth.")
    }

    fun conversationIdFor(uidA: String, uidB: String): String =
        listOf(uidA, uidB).sorted().joinToString("_")

    suspend fun ensureUserProvisioned(defaultDisplayName: String): Result<IdentityKeyInfo> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val safeName = defaultDisplayName.trim().ifBlank { "Friend" }.take(40)
            val friendCode = crypto.generateFriendCode(uid)
            val keyInfo = crypto.getOrCreateIdentityKey(uid)

            // 1. Private settings
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val existingSettings = userRef.get().await()
            if (!existingSettings.exists()) {
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "friendCode" to friendCode,
                        "darkTheme" to true,
                        "defaultScene" to AmbientScene.RAIN.id,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 2. Public E2EE key directory (zero PII)
            val profileRef = db.collection("publicProfiles").document(uid)
            path = profileRef.path
            val existingProfile = profileRef.get().await()
            if (!existingProfile.exists()) {
                profileRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "friendCode" to friendCode,
                        "publicKeyB64" to keyInfo.publicKeyB64,
                        "keyFingerprint" to keyInfo.fingerprint,
                        "statusText" to "Here quietly",
                        "feelingMood" to FeelingMood.PEACEFUL.id,
                        "searchable" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val storedKey = existingProfile.getString("publicKeyB64")
                if (storedKey != keyInfo.publicKeyB64) {
                    profileRef.update(
                        mapOf(
                            "publicKeyB64" to keyInfo.publicKeyB64,
                            "keyFingerprint" to keyInfo.fingerprint,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            // 3. Ensure Quiet Journal self-conversation exists so E2EE works immediately
            val selfConvId = conversationIdFor(uid, uid)
            val selfConvRef = db.collection("conversations").document(selfConvId)
            path = selfConvRef.path
            val existingSelfConv = selfConvRef.get().await()
            if (!existingSelfConv.exists()) {
                val display = existingSettings.getString("displayName") ?: safeName
                val sessionKey = crypto.deriveSessionKey(uid, uid, keyInfo.keyPair.private, keyInfo.publicKeyB64)
                val welcomeText = "Welcome to your private Quiet Journal. Every note here is end-to-end encrypted on your device before reaching the cloud."
                val enc = crypto.encrypt(welcomeText, sessionKey)

                selfConvRef.set(
                    mapOf(
                        "memberUids" to listOf(uid),
                        "memberNames" to mapOf(uid to display),
                        "createdBy" to uid,
                        "lastCiphertextB64" to enc.ciphertextB64,
                        "lastIvB64" to enc.ivB64,
                        "lastSenderUid" to uid,
                        "lastMessageType" to "text",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                val msgRef = selfConvRef.collection("messages").document()
                msgRef.set(
                    mapOf(
                        "memberUids" to listOf(uid),
                        "senderUid" to uid,
                        "ciphertextB64" to enc.ciphertextB64,
                        "ivB64" to enc.ivB64,
                        "cipherVersion" to enc.cipherVersion,
                        "messageType" to "text",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(keyInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserSettings(uid: String): Flow<UserSettings?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logIfActiveFirestoreError(uid, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeMyProfile(uid: String): Flow<PublicProfile?> = flow {
        val path = "publicProfiles/$uid"
        emitAll(
            db.collection("publicProfiles").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.also { profileCache[uid] = it }
                }
                .catch { error ->
                    logIfActiveFirestoreError(uid, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeConversations(uid: String): Flow<List<Conversation>> = flow {
        val path = "conversations"
        emitAll(
            db.collection("conversations")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logIfActiveFirestoreError(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMessages(convId: String, uid: String): Flow<List<EncryptedMessage>> = flow {
        val path = "conversations/$convId/messages"
        emitAll(
            db.collection("conversations").document(convId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logIfActiveFirestoreError(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun getPublicProfile(targetUid: String, forceRefresh: Boolean = false): PublicProfile? {
        if (!forceRefresh) {
            profileCache[targetUid]?.let { return it }
        }
        return try {
            val snap = db.collection("publicProfiles").document(targetUid).get().await()
            snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.also { profileCache[targetUid] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "publicProfiles/$targetUid")
            null
        }
    }

    suspend fun findProfileByFriendCode(rawCode: String): Result<PublicProfile> {
        val normalized = rawCode.trim().uppercase()
        if (normalized.length < 4 || normalized.length > 20) {
            return Result.failure(IllegalArgumentException("Enter a valid friend code (e.g. HRTH-4K9M)."))
        }
        return try {
            requireUserId()
            val querySnap = db.collection("publicProfiles")
                .whereEqualTo("searchable", true)
                .whereEqualTo("friendCode", normalized)
                .limit(1)
                .get()
                .await()
            val found = querySnap.documents.firstOrNull()
                ?.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (found != null) {
                profileCache[found.userId] = found
                Result.success(found)
            } else {
                Result.failure(NoSuchElementException("No sanctuary found for code $normalized."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "publicProfiles")
            Result.failure(e)
        }
    }

    suspend fun findProfileByPhoneNumber(rawPhone: String): Result<PublicProfile> {
        val normalized = crypto.normalizePhoneNumber(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Enter a valid phone number with country code (e.g. +1 555 234 5678)."))
        val phoneHash = crypto.hashPhoneNumber(normalized)
        val indexPath = "phoneIndex/$phoneHash"
        return try {
            requireUserId()
            val indexSnap = db.collection("phoneIndex").document(phoneHash).get().await()
            if (!indexSnap.exists()) {
                return Result.failure(NoSuchElementException("No Hearth account linked to that phone number yet."))
            }
            val targetUid = indexSnap.getString("userId")
                ?: return Result.failure(NoSuchElementException("No Hearth account linked to that phone number yet."))
            val profile = getPublicProfile(targetUid, forceRefresh = true)
                ?: return Result.failure(NoSuchElementException("Could not retrieve public encryption key for that contact."))
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, indexPath)
            Result.failure(e)
        }
    }

    suspend fun linkPhoneNumber(rawPhone: String, previousHash: String): Result<String> {
        val normalized = crypto.normalizePhoneNumber(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Enter a valid phone number with country code (e.g. +1 555 234 5678)."))
        val newHash = crypto.hashPhoneNumber(normalized)
        var path = "phoneIndex/$newHash"
        return try {
            val uid = requireUserId()
            val indexRef = db.collection("phoneIndex").document(newHash)
            val existing = indexRef.get().await()
            if (existing.exists() && existing.getString("userId") != uid) {
                return Result.failure(IllegalStateException("This phone number is already linked to another Hearth account."))
            }
            if (previousHash.isNotBlank() && previousHash != newHash) {
                runCatching {
                    db.collection("phoneIndex").document(previousHash).delete().await()
                }
            }
            if (!existing.exists()) {
                indexRef.set(
                    mapOf(
                        "userId" to uid,
                        "phoneHash" to newHash,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val userRef = db.collection("users").document(uid)
            path = userRef.path
            userRef.update(
                mapOf(
                    "phoneNumber" to normalized,
                    "phoneHash" to newHash,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(normalized)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun unlinkPhoneNumber(currentHash: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            if (currentHash.isNotBlank()) {
                path = "phoneIndex/$currentHash"
                val indexRef = db.collection("phoneIndex").document(currentHash)
                val snap = indexRef.get().await()
                if (snap.exists() && snap.getString("userId") == uid) {
                    indexRef.delete().await()
                }
            }
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            userRef.update(
                mapOf(
                    "phoneNumber" to FieldValue.delete(),
                    "phoneHash" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun startEncryptedConversation(
        myDisplayName: String,
        peer: PublicProfile
    ): Result<String> {
        var path = "conversations"
        return try {
            val uid = requireUserId()
            val convId = conversationIdFor(uid, peer.userId)
            val convRef = db.collection("conversations").document(convId)
            path = convRef.path
            val existing = convRef.get().await()
            if (!existing.exists()) {
                val members = if (uid == peer.userId) listOf(uid) else listOf(uid, peer.userId).sorted()
                val names = if (uid == peer.userId) {
                    mapOf(uid to myDisplayName.take(40))
                } else {
                    mapOf(uid to myDisplayName.take(40), peer.userId to peer.displayName.take(40))
                }
                convRef.set(
                    mapOf(
                        "memberUids" to members,
                        "memberNames" to names,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMessage(
        convId: String,
        memberUids: List<String>,
        sessionKey: SecretKey,
        plaintext: String,
        messageType: String = "text",
        ambientScene: AmbientScene? = null,
        previewOverride: String? = null
    ): Result<Unit> {
        val cleaned = plaintext.trim()
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val maxLen = if (messageType == "sticker") 85_000 else 2000
        if (cleaned.length > maxLen) {
            return Result.failure(
                IllegalArgumentException(
                    if (messageType == "sticker") "Sticker image is too large to encrypt."
                    else "Message is too long (max 2,000 characters)."
                )
            )
        }

        var path = "conversations/$convId/messages"
        return try {
            val uid = requireUserId()
            val encrypted = crypto.encrypt(cleaned, sessionKey)
            val previewEncrypted = if (previewOverride != null) {
                crypto.encrypt(previewOverride, sessionKey)
            } else {
                encrypted
            }
            val msgRef = db.collection("conversations").document(convId).collection("messages").document()
            path = msgRef.path

            val msgPayload = mapOf(
                "memberUids" to memberUids,
                "senderUid" to uid,
                "ciphertextB64" to encrypted.ciphertextB64,
                "ivB64" to encrypted.ivB64,
                "cipherVersion" to encrypted.cipherVersion,
                "messageType" to messageType,
                "ambientScene" to ambientScene?.id,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            msgRef.set(msgPayload).await()

            val convUpdate = mapOf(
                "lastCiphertextB64" to previewEncrypted.ciphertextB64,
                "lastIvB64" to previewEncrypted.ivB64,
                "lastSenderUid" to uid,
                "lastMessageType" to messageType,
                "lastAmbientScene" to ambientScene?.id,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.collection("conversations").document(convId).update(convUpdate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(convId: String, messageId: String): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(convId)
                .collection("messages").document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeRoomMembers(roomId: String, uid: String): Flow<List<PresenceMember>> = flow {
        val path = "presenceRooms/$roomId/members"
        emitAll(
            db.collection("presenceRooms").document(roomId)
                .collection("members")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PresenceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logIfActiveFirestoreError(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun joinOrUpdatePresenceRoom(
        roomId: String,
        displayName: String,
        activity: PresenceActivity,
        intention: String,
        scene: AmbientScene
    ): Result<Unit> {
        var path = "presenceRooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val seatRef = db.collection("presenceRooms").document(roomId)
                .collection("members").document(uid)
            path = seatRef.path
            val safeName = displayName.trim().ifBlank { "Friend" }.take(40)
            val safeIntention = intention.trim().take(80)

            val existing = seatRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "roomId" to roomId,
                    "displayName" to safeName,
                    "activity" to activity.id,
                    "intention" to safeIntention.ifEmpty { null },
                    "soundScene" to scene.id,
                    "warmthCount" to 0L,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                seatRef.set(payload).await()
            } else {
                val update = mapOf(
                    "displayName" to safeName,
                    "activity" to activity.id,
                    "intention" to safeIntention,
                    "soundScene" to scene.id,
                    "active" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                seatRef.update(update).await()
            }

            db.collection("publicProfiles").document(uid)
                .update(
                    mapOf(
                        "activeRoomId" to roomId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun leavePresenceRoom(roomId: String): Result<Unit> {
        var path = "presenceRooms/$roomId/members"
        return try {
            val uid = requireUserId()
            val seatRef = db.collection("presenceRooms").document(roomId)
                .collection("members").document(uid)
            path = seatRef.path
            seatRef.delete().await()
            db.collection("publicProfiles").document(uid)
                .update(
                    mapOf(
                        "activeRoomId" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun sendRoomWarmth(roomId: String, targetUid: String): Result<Unit> {
        val path = "presenceRooms/$roomId/members/$targetUid"
        return try {
            requireUserId()
            db.collection("presenceRooms").document(roomId)
                .collection("members").document(targetUid)
                .update(
                    mapOf(
                        "warmthCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        displayName: String,
        statusText: String,
        darkTheme: Boolean,
        defaultScene: AmbientScene
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().ifBlank { "Friend" }.take(40)
            val safeStatus = statusText.trim().take(80)
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            userRef.update(
                mapOf(
                    "displayName" to safeName,
                    "darkTheme" to darkTheme,
                    "defaultScene" to defaultScene.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val profileRef = db.collection("publicProfiles").document(uid)
            path = profileRef.path
            profileRef.update(
                mapOf(
                    "displayName" to safeName,
                    "statusText" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAvatar(avatarB64: String): Result<Unit> {
        var path = "publicProfiles"
        return try {
            val uid = requireUserId()
            if (avatarB64.length > 80_000) {
                return Result.failure(IllegalArgumentException("Profile photo is too large. Please pick another image."))
            }
            val profileRef = db.collection("publicProfiles").document(uid)
            path = profileRef.path
            val avatarValue: Any = if (avatarB64.isBlank()) FieldValue.delete() else avatarB64
            profileRef.update(
                mapOf(
                    "avatarB64" to avatarValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            profileCache[uid]?.let { cached ->
                profileCache[uid] = cached.copy(avatarB64 = avatarB64)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFeelingStatus(mood: FeelingMood, statusText: String): Result<Unit> {
        var path = "publicProfiles"
        return try {
            val uid = requireUserId()
            val safeStatus = statusText.trim().take(80)
            val profileRef = db.collection("publicProfiles").document(uid)
            path = profileRef.path
            profileRef.update(
                mapOf(
                    "feelingMood" to mood.id,
                    "statusText" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            profileCache[uid]?.let { cached ->
                profileCache[uid] = cached.copy(feelingMood = mood.id, statusText = safeStatus)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rotateIdentityKey(): Result<IdentityKeyInfo> {
        var path = "publicProfiles"
        return try {
            val uid = requireUserId()
            val newKey = crypto.rotateIdentityKey(uid)
            val profileRef = db.collection("publicProfiles").document(uid)
            path = profileRef.path
            profileRef.update(
                mapOf(
                    "publicKeyB64" to newKey.publicKeyB64,
                    "keyFingerprint" to newKey.fingerprint,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(newKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun logIfActiveFirestoreError(
        uid: String,
        error: Throwable,
        op: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
